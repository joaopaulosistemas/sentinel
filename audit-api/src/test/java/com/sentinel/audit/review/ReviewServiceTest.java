package com.sentinel.audit.review;

import com.sentinel.audit.events.SystemRemoval;
import com.sentinel.audit.model.AuditedSystem;
import com.sentinel.audit.repository.AuditedSystemRepository;
import jakarta.enterprise.inject.Vetoed;
import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Revisão do Claude: sugestões e funil das regras locais (proposta, revisão, amostra, observação fora da nota,
 * promoção). Repositórios e consultas de evidência em memória.
 */
class ReviewServiceTest {

    private static final String YAML = """
            rules:
              - id: local-sem-system-out
                languages: [java]
                message: Use o logger em vez de System.out
                severity: WARNING
                pattern: System.out.println(...)
            """;
    private static final String SLUG = "sem-system-out";

    private static void setId(Object entity, long id) {
        try {
            Field f = entity.getClass().getDeclaredField("id");
            f.setAccessible(true);
            f.set(entity, id);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    @Vetoed // fora do CDI: herda de um bean e, sem isto, o Quarkus acusa dependência ambígua
    static final class FakeSuggestions extends ReviewSuggestionRepository {
        final List<ReviewSuggestion> rows = new ArrayList<>();
        final List<Object> deletedFor = new ArrayList<>();
        long next = 1;

        @Override
        public void persist(ReviewSuggestion s) {
            setId(s, next++);
            rows.add(s);
        }

        @Override
        public ReviewSuggestion findById(Long id) {
            return rows.stream().filter(s -> s.getId().equals(id)).findFirst().orElse(null);
        }

        @Override
        public List<ReviewSuggestion> forSystem(Long systemId) {
            return rows.stream().filter(s -> s.getSystemId().equals(systemId)).toList();
        }

        @Override
        public long openCount(Long systemId) {
            return rows.stream().filter(s -> s.getSystemId().equals(systemId) && s.getStatus() == SuggestionStatus.OPEN).count();
        }

        @Override
        public long delete(String field, Object... params) {
            deletedFor.add(params[0]);
            int before = rows.size();
            rows.removeIf(s -> s.getSystemId().equals(params[0]));
            return before - rows.size();
        }
    }

    @Vetoed // fora do CDI: herda de um bean e, sem isto, o Quarkus acusa dependência ambígua
    static final class FakeProposals extends RuleProposalRepository {
        final List<RuleProposal> rows = new ArrayList<>();
        final List<Object> deletedFor = new ArrayList<>();
        long next = 100;

        @Override
        public void persist(RuleProposal p) {
            setId(p, next++);
            rows.add(p);
        }

        @Override
        public RuleProposal findById(Long id) {
            return rows.stream().filter(p -> p.getId().equals(id)).findFirst().orElse(null);
        }

        @Override
        public List<RuleProposal> forSystem(Long systemId) {
            return rows.stream().filter(p -> p.getSystemId().equals(systemId)).toList();
        }

        @Override
        public RuleProposal bySlug(Long systemId, String slug) {
            return rows.stream().filter(p -> p.getSystemId().equals(systemId) && p.getSlug().equals(slug)).findFirst().orElse(null);
        }

        @Override
        public List<RuleProposal> running(Long systemId) {
            return rows.stream().filter(p -> p.getSystemId().equals(systemId) && p.getStage().runs()).toList();
        }

        @Override
        public long activeCount(Long systemId) {
            return rows.stream().filter(p -> p.getSystemId().equals(systemId) && !p.getStage().terminal()).count();
        }

        @Override
        public long promotedCopies(Long originId) {
            return rows.stream().filter(p -> originId.equals(p.getCopiedFromId()) && p.getStage() == RuleStage.PROMOTED).count();
        }

        @Override
        public long delete(String field, Object... params) {
            deletedFor.add(params[0]);
            int before = rows.size();
            rows.removeIf(p -> p.getSystemId().equals(params[0]));
            return before - rows.size();
        }
    }

    @Vetoed // fora do CDI: herda de um bean e, sem isto, o Quarkus acusa dependência ambígua
    static final class FakeSystems extends AuditedSystemRepository {
        final Map<Long, AuditedSystem> rows = new HashMap<>();

        @Override
        public Optional<AuditedSystem> findByIdOptional(Long id) {
            return Optional.ofNullable(rows.get(id));
        }
    }

    /** Respostas das três consultas de evidência (achados, falsos positivos, auditorias) e os parâmetros recebidos. */
    static final class Evidence {
        long hits;
        long falsePositives;
        long audits;
        final List<Map<String, Object>> params = new ArrayList<>();

        EntityManager entityManager() {
            return (EntityManager) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{EntityManager.class},
                    (proxy, method, args) -> {
                        if (!"createQuery".equals(method.getName())) {
                            throw new UnsupportedOperationException(method.getName());
                        }
                        String jpql = (String) args[0];
                        long value = jpql.contains("from FindingSuppression") ? falsePositives
                                : jpql.contains("from AuditRun") ? audits : hits;
                        return query(value);
                    });
        }

        private TypedQuery<?> query(long value) {
            Map<String, Object> bound = new HashMap<>();
            params.add(bound);
            return (TypedQuery<?>) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{TypedQuery.class},
                    (proxy, method, args) -> switch (method.getName()) {
                        case "setParameter" -> {
                            bound.put((String) args[0], args[1]);
                            yield proxy;
                        }
                        case "getSingleResult" -> value;
                        default -> throw new UnsupportedOperationException(method.getName());
                    });
        }
    }

    private ReviewService service;
    private FakeSuggestions suggestions;
    private FakeProposals proposals;
    private FakeSystems systems;
    private Evidence evidence;

    @BeforeEach
    void setUp() {
        suggestions = new FakeSuggestions();
        proposals = new FakeProposals();
        systems = new FakeSystems();
        evidence = new Evidence();
        AuditedSystem other = new AuditedSystem();
        other.setId(2L);
        systems.rows.put(2L, other);
        service = new ReviewService();
        service.suggestions = suggestions;
        service.proposals = proposals;
        service.systems = systems;
        service.em = evidence.entityManager();
        service.minPrecision = 0.90;
        service.minHits = 5;
    }

    private RuleProposal proposed() {
        return service.propose(1L, SLUG, "Sem System.out", "Use o logger", YAML);
    }

    private RuleProposal atStage(RuleStage stage) {
        RuleProposal p = proposed();
        if (stage == RuleStage.PROPOSED) {
            return p;
        }
        service.review(1L, p.getId());
        if (stage == RuleStage.REVIEWED) {
            return p;
        }
        service.sampleTest(1L, p.getId(), true, null);
        if (stage == RuleStage.SAMPLE_PASSED) {
            return p;
        }
        service.startObservation(1L, p.getId());
        if (stage == RuleStage.OBSERVING) {
            return p;
        }
        evidence.hits = 10;
        evidence.audits = 1;
        return service.promote(1L, p.getId(), null);
    }

    // ---- sugestões ----

    @Test
    void sugestaoSemTituloERecusada() {
        assertThrows(IllegalArgumentException.class,
                () -> service.addSuggestion(1L, new ReviewService.Suggestion("  ", "d", null, null, null)));
        assertThrows(IllegalArgumentException.class,
                () -> service.addSuggestion(1L, new ReviewService.Suggestion(null, "d", null, null, null)));
        assertTrue(suggestions.rows.isEmpty());
    }

    @Test
    void sugestaoGuardaTextoAparadoENoTamanhoDaColuna() {
        ReviewSuggestion s = service.addSuggestion(1L, new ReviewService.Suggestion(
                "  " + "t".repeat(250) + "  ", " detalhe ", "  ", " src/A.java ", 0));

        assertEquals(200, s.getTitle().length());
        assertEquals("detalhe", s.getDetail());
        assertNull(s.getRuleRef(), "referência em branco vira nula");
        assertEquals("src/A.java", s.getFilePath());
        assertNull(s.getLineNumber(), "linha zero ou negativa não aponta lugar nenhum");
        assertEquals(SuggestionStatus.OPEN, s.getStatus());
        assertEquals(1L, s.getSystemId());
    }

    @Test
    void sugestaoGuardaLinhaPositiva() {
        assertEquals(12, service.addSuggestion(1L, new ReviewService.Suggestion("t", null, "r", "f", 12)).getLineNumber());
    }

    @Test
    void limiteDeSugestoesAbertasPorSistema() {
        for (int i = 0; i < ReviewService.MAX_OPEN_SUGGESTIONS; i++) {
            service.addSuggestion(1L, new ReviewService.Suggestion("s" + i, null, null, null, null));
        }

        assertThrows(IllegalArgumentException.class,
                () -> service.addSuggestion(1L, new ReviewService.Suggestion("mais uma", null, null, null, null)));
        assertNotNull(service.addSuggestion(2L, new ReviewService.Suggestion("outro sistema", null, null, null, null)));

        service.setSuggestionStatus(1L, suggestions.rows.get(0).getId(), SuggestionStatus.DISMISSED);
        assertNotNull(service.addSuggestion(1L, new ReviewService.Suggestion("cabe de novo", null, null, null, null)));
    }

    @Test
    void decidirSugestaoMarcaQuandoEReabrirLimpa() {
        ReviewSuggestion s = service.addSuggestion(1L, new ReviewService.Suggestion("t", null, null, null, null));

        service.setSuggestionStatus(1L, s.getId(), SuggestionStatus.ADDRESSED);
        assertEquals(SuggestionStatus.ADDRESSED, s.getStatus());
        assertNotNull(s.getDecidedAt());

        service.setSuggestionStatus(1L, s.getId(), SuggestionStatus.OPEN);
        assertNull(s.getDecidedAt());
    }

    @Test
    void sugestaoDeOutroSistemaNaoEEncontrada() {
        ReviewSuggestion s = service.addSuggestion(1L, new ReviewService.Suggestion("t", null, null, null, null));

        assertThrows(IllegalArgumentException.class, () -> service.setSuggestionStatus(2L, s.getId(), SuggestionStatus.DISMISSED));
        assertThrows(IllegalArgumentException.class, () -> service.setSuggestionStatus(1L, 999L, SuggestionStatus.DISMISSED));
        assertEquals(SuggestionStatus.OPEN, s.getStatus());
    }

    // ---- proposta ----

    @Test
    void propostaValidaComecaNoInicioDoFunil() {
        RuleProposal p = proposed();

        assertEquals(RuleStage.PROPOSED, p.getStage());
        assertEquals(SLUG, p.getSlug());
        assertEquals(1L, p.getSystemId());
        assertEquals(YAML, p.getSemgrepYaml());
        assertFalse(p.getStage().runs(), "proposta não roda nas auditorias");
    }

    @Test
    void propostaComRegraInvalidaOuSemTituloERecusada() {
        assertThrows(IllegalArgumentException.class, () -> service.propose(1L, "outro-id", "t", null, YAML));
        assertThrows(IllegalArgumentException.class, () -> service.propose(1L, SLUG, "t", null, "rules: []"));
        assertThrows(IllegalArgumentException.class, () -> service.propose(1L, SLUG, " ", null, YAML));
        assertTrue(proposals.rows.isEmpty());
    }

    @Test
    void mesmoIdNoMesmoSistemaERecusadoEmOutroSistemaNao() {
        proposed();

        assertThrows(IllegalArgumentException.class, () -> proposed());
        assertNotNull(service.propose(2L, SLUG, "t", null, YAML));
    }

    @Test
    void limiteDeRegrasEmAndamento() {
        for (int i = 0; i < ReviewService.MAX_ACTIVE_PROPOSALS; i++) {
            String slug = "regra-" + i;
            service.propose(1L, slug, "t", null, YAML.replace(SLUG, slug));
        }

        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> proposed());
        assertTrue(e.getMessage().contains(String.valueOf(ReviewService.MAX_ACTIVE_PROPOSALS)));
    }

    // ---- funil ----

    @Test
    void funilAndaUmPassoDeCadaVez() {
        RuleProposal p = proposed();

        assertThrows(IllegalArgumentException.class, () -> service.sampleTest(1L, p.getId(), true, null));
        assertThrows(IllegalArgumentException.class, () -> service.startObservation(1L, p.getId()));
        assertThrows(IllegalArgumentException.class, () -> service.promote(1L, p.getId(), null));

        assertEquals(RuleStage.REVIEWED, service.review(1L, p.getId()).getStage());
        assertThrows(IllegalArgumentException.class, () -> service.review(1L, p.getId()));
    }

    @Test
    void amostraReprovadaGuardaAAnotacaoEFicaNaRevisao() {
        RuleProposal p = atStage(RuleStage.REVIEWED);

        service.sampleTest(1L, p.getId(), false, "  pegou 3 falsos positivos  ");

        assertEquals(RuleStage.REVIEWED, p.getStage());
        assertEquals("pegou 3 falsos positivos", p.getSampleNote());
        assertEquals(RuleStage.SAMPLE_PASSED, service.sampleTest(1L, p.getId(), true, null).getStage());
    }

    @Test
    void observacaoMarcaOInicioEPassaARodarForaDaNota() {
        RuleProposal p = atStage(RuleStage.SAMPLE_PASSED);
        LocalDateTime before = LocalDateTime.now().minusSeconds(1);

        service.startObservation(1L, p.getId());

        assertEquals(RuleStage.OBSERVING, p.getStage());
        assertTrue(p.getObservationStartedAt().isAfter(before));
        assertEquals(List.of(p), service.runningRules(1L));
    }

    @Test
    void promoverExigeEvidencia() {
        RuleProposal p = atStage(RuleStage.OBSERVING);

        evidence.hits = 10;
        evidence.audits = 0;
        assertThrows(IllegalArgumentException.class, () -> service.promote(1L, p.getId(), null), "sem auditoria depois do início");

        evidence.audits = 1;
        evidence.hits = 4;
        assertThrows(IllegalArgumentException.class, () -> service.promote(1L, p.getId(), null), "poucos achados");

        evidence.hits = 10;
        evidence.falsePositives = 2;
        IllegalArgumentException low = assertThrows(IllegalArgumentException.class, () -> service.promote(1L, p.getId(), null));
        assertTrue(low.getMessage().contains("Precisão"), low.getMessage());
        assertEquals(RuleStage.OBSERVING, p.getStage());

        evidence.falsePositives = 1;
        service.promote(1L, p.getId(), "  boa regra ");
        assertEquals(RuleStage.PROMOTED, p.getStage());
        assertEquals("boa regra", p.getDecisionNote());
        assertNotNull(p.getDecidedAt());
    }

    @Test
    void precisaoMinimaVemDaConfiguracao() {
        RuleProposal p = atStage(RuleStage.OBSERVING);
        service.minPrecision = 0.75;
        evidence.hits = 8;
        evidence.audits = 1;
        evidence.falsePositives = 2;

        assertEquals(RuleStage.PROMOTED, service.promote(1L, p.getId(), null).getStage());
    }

    @Test
    void evidenciaAntesDaObservacaoEZero() {
        RuleProposal p = proposed();
        evidence.hits = 9;

        RuleFunnel.Evidence e = service.evidence(p);

        assertEquals(new RuleFunnel.Evidence(0, 0, 0), e);
        assertTrue(evidence.params.isEmpty(), "nem consulta o banco");
    }

    @Test
    void evidenciaContaDesdeOInicioDaObservacaoComOIdDoSemgrep() {
        RuleProposal p = atStage(RuleStage.OBSERVING);
        evidence.hits = 7;
        evidence.falsePositives = 2;
        evidence.audits = 3;

        assertEquals(new RuleFunnel.Evidence(7, 2, 3), service.evidence(p));
        assertEquals(3, evidence.params.size());
        for (Map<String, Object> bound : evidence.params) {
            assertEquals(1L, bound.get("sid"));
            assertEquals(p.getObservationStartedAt(), bound.get("since"));
        }
        assertEquals("local-" + SLUG, evidence.params.get(0).get("rid"));
        assertEquals("%.local-" + SLUG, evidence.params.get(0).get("suffix"));
    }

    @Test
    void falsosPositivosNuncaPassamDosAchados() {
        RuleProposal p = atStage(RuleStage.OBSERVING);
        evidence.hits = 2;
        evidence.falsePositives = 5;
        evidence.audits = 1;

        RuleFunnel.Evidence e = service.evidence(p);

        assertEquals(2, e.falsePositives());
        assertEquals(0.0, e.precision());
    }

    // ---- descarte e restauração ----

    @Test
    void descartarGuardaAEtapaEPromovidaNaoEDescartada() {
        RuleProposal p = atStage(RuleStage.REVIEWED);

        service.discard(1L, p.getId(), " ruidosa ");

        assertEquals(RuleStage.DISCARDED, p.getStage());
        assertEquals(RuleStage.REVIEWED, p.getPreviousStage());
        assertEquals("ruidosa", p.getDecisionNote());
        assertThrows(IllegalArgumentException.class, () -> service.discard(1L, p.getId(), null));

        RuleProposal promoted = service.propose(1L, "outra-regra", "t", null, YAML.replace(SLUG, "outra-regra"));
        service.review(1L, promoted.getId());
        service.sampleTest(1L, promoted.getId(), true, null);
        service.startObservation(1L, promoted.getId());
        evidence.hits = 10;
        evidence.audits = 1;
        service.promote(1L, promoted.getId(), null);
        assertThrows(IllegalArgumentException.class, () -> service.discard(1L, promoted.getId(), null));
    }

    @Test
    void restaurarVoltaParaAEtapaAnteriorELimpaADecisao() {
        RuleProposal p = atStage(RuleStage.SAMPLE_PASSED);
        service.discard(1L, p.getId(), "engano");

        service.restore(1L, p.getId());

        assertEquals(RuleStage.SAMPLE_PASSED, p.getStage());
        assertNull(p.getPreviousStage());
        assertNull(p.getDecidedAt());
        assertNull(p.getDecisionNote());
        assertThrows(IllegalArgumentException.class, () -> service.restore(1L, p.getId()), "só descartada é restaurada");
    }

    @Test
    void restaurarObservacaoRecomecaAContagem() {
        RuleProposal p = atStage(RuleStage.OBSERVING);
        LocalDateTime old = LocalDateTime.now().minusDays(30);
        p.setObservationStartedAt(old);
        service.discard(1L, p.getId(), null);

        service.restore(1L, p.getId());

        assertEquals(RuleStage.OBSERVING, p.getStage());
        assertTrue(p.getObservationStartedAt().isAfter(old), "auditorias sem a regra não contam como observação");
    }

    @Test
    void restaurarRespeitaOLimiteDeRegrasEmAndamento() {
        RuleProposal p = proposed();
        service.discard(1L, p.getId(), null);
        for (int i = 0; i < ReviewService.MAX_ACTIVE_PROPOSALS; i++) {
            String slug = "regra-" + i;
            service.propose(1L, slug, "t", null, YAML.replace(SLUG, slug));
        }

        assertThrows(IllegalArgumentException.class, () -> service.restore(1L, p.getId()));
        assertEquals(RuleStage.DISCARDED, p.getStage());
    }

    // ---- cópia para outro sistema ----

    @Test
    void soRegraPromovidaECopiada() {
        RuleProposal p = atStage(RuleStage.OBSERVING);

        assertThrows(IllegalArgumentException.class, () -> service.copyTo(1L, p.getId(), 2L));
    }

    @Test
    void copiaVaiDiretoParaObservacaoNoOutroSistema() {
        RuleProposal origin = atStage(RuleStage.PROMOTED);

        RuleProposal copy = service.copyTo(1L, origin.getId(), 2L);

        assertEquals(2L, copy.getSystemId());
        assertEquals(RuleStage.OBSERVING, copy.getStage());
        assertEquals(origin.getId(), copy.getCopiedFromId());
        assertEquals(origin.getSemgrepYaml(), copy.getSemgrepYaml());
        assertNotNull(copy.getObservationStartedAt());
        assertEquals(List.of(copy), service.runningRules(2L));
    }

    @Test
    void copiaPrecisaDeOutroSistemaExistenteSemARegraIgual() {
        RuleProposal origin = atStage(RuleStage.PROMOTED);

        assertThrows(IllegalArgumentException.class, () -> service.copyTo(1L, origin.getId(), 1L), "mesmo sistema");
        assertThrows(IllegalArgumentException.class, () -> service.copyTo(1L, origin.getId(), null));
        assertThrows(IllegalArgumentException.class, () -> service.copyTo(1L, origin.getId(), 99L), "sistema inexistente");

        service.copyTo(1L, origin.getId(), 2L);
        assertThrows(IllegalArgumentException.class, () -> service.copyTo(1L, origin.getId(), 2L), "destino já tem");
    }

    @Test
    void vaiProPacoteCompartilhadoDepoisDeFuncionarEmOutroSistema() {
        RuleProposal origin = atStage(RuleStage.PROMOTED);
        assertFalse(service.view(origin).sharedEligible());

        RuleProposal copy = service.copyTo(1L, origin.getId(), 2L);
        service.promote(2L, copy.getId(), null);

        ReviewService.ProposalView view = service.view(origin);
        assertTrue(view.sharedEligible());
        assertEquals(0.90, view.minPrecision());
        assertEquals(5, view.minHits());
    }

    @Test
    void regraDeOutroSistemaNaoEEncontrada() {
        RuleProposal p = proposed();

        assertThrows(IllegalArgumentException.class, () -> service.review(2L, p.getId()));
        assertThrows(IllegalArgumentException.class, () -> service.review(1L, 999L));
        assertEquals(RuleStage.PROPOSED, p.getStage());
    }

    // ---- remoção do sistema ----

    @Test
    void remocaoDoSistemaApagaSugestoesERegrasSoDele() {
        service.addSuggestion(1L, new ReviewService.Suggestion("t", null, null, null, null));
        proposed();
        ReviewSuggestion kept = service.addSuggestion(2L, new ReviewService.Suggestion("t", null, null, null, null));

        service.onSystemRemoval(new SystemRemoval(1L));

        assertEquals(List.of(kept), suggestions.rows);
        assertTrue(proposals.rows.isEmpty());
        assertEquals(List.of(1L), suggestions.deletedFor);
        assertEquals(List.of(1L), proposals.deletedFor);
    }

    @Test
    void listagensSaoDoProprioSistema() {
        RuleProposal own = proposed();
        service.propose(2L, SLUG, "t", null, YAML);

        List<ReviewService.ProposalView> views = service.proposals(1L);

        assertEquals(1, views.size());
        assertSame(own, views.get(0).proposal());

        ReviewSuggestion mine = service.addSuggestion(1L, new ReviewService.Suggestion("t", null, null, null, null));
        service.addSuggestion(2L, new ReviewService.Suggestion("t", null, null, null, null));
        assertEquals(List.of(mine), service.suggestions(1L));
    }
}
