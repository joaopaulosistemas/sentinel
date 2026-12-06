package com.sentinel.audit.actions;

import com.sentinel.audit.config.JsonMappers;
import com.sentinel.audit.dto.SuppressRequest;
import com.sentinel.audit.events.SystemRemoval;
import com.sentinel.audit.model.AuditRun;
import com.sentinel.audit.model.AuditStatus;
import com.sentinel.audit.model.AuditedSystem;
import com.sentinel.audit.model.Finding;
import com.sentinel.audit.model.FindingSuppression;
import com.sentinel.audit.model.SuppressionReason;
import com.sentinel.audit.repository.AuditRunRepository;
import com.sentinel.audit.repository.AuditedSystemRepository;
import com.sentinel.audit.repository.FindingRepository;
import com.sentinel.audit.service.AuditRequestService;
import com.sentinel.audit.service.FindingLifecycleService;
import jakarta.enterprise.inject.Vetoed;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Portão de aprovação dos pedidos do Claude: só uma pessoa aprova, e só o que ainda vale. Tudo em memória
 * (repositórios, auditoria e supressão de mentira; o ObjectMapper é o real).
 */
class PendingActionServiceTest {

    private static final Long SYS = 1L;
    private static final Long OTHER = 2L;
    private static final String WHY = "Constante de teste, não vem do usuário.";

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
    static final class FakePending extends PendingActionRepository {
        final List<PendingAction> rows = new ArrayList<>();
        final List<Object> deletedFor = new ArrayList<>();
        long next = 1;

        @Override
        public void persist(PendingAction a) {
            setId(a, next++);
            rows.add(a);
        }

        @Override
        public PendingAction findById(Long id) {
            return rows.stream().filter(a -> a.getId().equals(id)).findFirst().orElse(null);
        }

        @Override
        public List<PendingAction> recent(Long systemId, int limit) {
            List<PendingAction> mine = new ArrayList<>(rows.stream().filter(a -> a.getSystemId().equals(systemId)).toList());
            java.util.Collections.reverse(mine); // mais novo primeiro (a ordem de inserção é a de criação)
            return mine.subList(0, Math.min(limit, mine.size()));
        }

        @Override
        public long pendingCount(Long systemId) {
            return rows.stream().filter(a -> a.getSystemId().equals(systemId) && a.getStatus() == PendingStatus.PENDING).count();
        }

        @Override
        public boolean hasPending(Long systemId, PendingKind kind, String payload) {
            return rows.stream().anyMatch(a -> a.getSystemId().equals(systemId) && a.getKind() == kind
                    && a.getStatus() == PendingStatus.PENDING && a.getPayload().equals(payload));
        }

        @Override
        public long delete(String field, Object... params) {
            deletedFor.add(params[0]);
            int before = rows.size();
            rows.removeIf(a -> a.getSystemId().equals(params[0]));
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

    @Vetoed // fora do CDI: herda de um bean e, sem isto, o Quarkus acusa dependência ambígua
    static final class FakeRuns extends AuditRunRepository {
        final Map<Long, List<AuditRun>> latestBySystem = new HashMap<>();

        @Override
        public List<AuditRun> findLatestCompleted(Long systemId, int limit) {
            List<AuditRun> all = latestBySystem.getOrDefault(systemId, List.of());
            return all.subList(0, Math.min(limit, all.size()));
        }
    }

    @Vetoed // fora do CDI: herda de um bean e, sem isto, o Quarkus acusa dependência ambígua
    static final class FakeFindings extends FindingRepository {
        final Map<Long, Finding> rows = new HashMap<>();

        @Override
        public Finding findById(Long id) {
            return rows.get(id);
        }
    }

    /** Auditoria de mentira: devolve o que o teste mandar e guarda o que recebeu. */
    @Vetoed // fora do CDI: herda de um bean e, sem isto, o Quarkus acusa dependência ambígua
    static final class FakeRequests extends AuditRequestService {
        Optional<AuditRun> answer = Optional.empty();
        final List<String> calls = new ArrayList<>();

        @Override
        public Optional<AuditRun> requestIfIdle(Long systemId, String branch, String triggeredBy) {
            calls.add(systemId + "|" + branch + "|" + triggeredBy);
            return answer;
        }
    }

    /** Supressões de mentira: o que está "no banco" é a lista {@code suppressions}. */
    @Vetoed // fora do CDI: herda de um bean e, sem isto, o Quarkus acusa dependência ambígua
    static final class FakeLifecycle extends FindingLifecycleService {
        final List<FindingSuppression> suppressions = new ArrayList<>();
        final List<Long> suppressedFindings = new ArrayList<>();
        final List<SuppressRequest> requests = new ArrayList<>();
        final List<Long> removed = new ArrayList<>();
        long next = 700;

        @Override
        public FindingSuppression suppress(Long findingId, SuppressRequest request) {
            suppressedFindings.add(findingId);
            requests.add(request);
            FindingSuppression s = new FindingSuppression();
            setId(s, next++);
            suppressions.add(s);
            return s;
        }

        @Override
        public List<FindingSuppression> listSuppressions(Long systemId) {
            return List.copyOf(suppressions);
        }

        @Override
        public void removeSuppression(Long systemId, Long suppressionId) {
            removed.add(suppressionId);
            suppressions.removeIf(s -> s.getId().equals(suppressionId));
        }
    }

    private PendingActionService service;
    private FakePending pending;
    private FakeSystems systems;
    private FakeRuns runs;
    private FakeFindings findings;
    private FakeRequests requests;
    private FakeLifecycle lifecycle;
    private AuditRun latestRun;

    @BeforeEach
    void setUp() {
        pending = new FakePending();
        systems = new FakeSystems();
        runs = new FakeRuns();
        findings = new FakeFindings();
        requests = new FakeRequests();
        lifecycle = new FakeLifecycle();
        systems.rows.put(SYS, system(SYS, "Sistema Um"));
        systems.rows.put(OTHER, system(OTHER, "Sistema Dois"));
        latestRun = completedRun(10L, SYS);
        runs.latestBySystem.put(SYS, List.of(latestRun));
        service = new PendingActionService();
        service.repository = pending;
        service.systems = systems;
        service.runs = runs;
        service.findings = findings;
        service.requestService = requests;
        service.lifecycle = lifecycle;
        service.mapper = JsonMappers.padrao();
    }

    // ---- apoio ----

    private static AuditedSystem system(Long id, String name) {
        AuditedSystem s = new AuditedSystem();
        s.setId(id);
        s.setName(name);
        return s;
    }

    private static AuditRun completedRun(Long id, Long systemId) {
        AuditRun r = new AuditRun();
        r.setId(id);
        r.setStatus(AuditStatus.COMPLETED);
        AuditedSystem s = new AuditedSystem();
        s.setId(systemId);
        r.setSystem(s);
        return r;
    }

    private Finding finding(Long id, AuditRun run, String ruleId, String path, String title) {
        Finding f = new Finding();
        f.setId(id);
        f.setAuditRun(run);
        f.setRuleId(ruleId);
        f.setFilePath(path);
        f.setTitle(title);
        findings.rows.put(id, f);
        return f;
    }

    private Finding ownFinding(Long id) {
        return finding(id, latestRun, "java-sqli", "src/A.java", "Injeção de SQL");
    }

    /** Põe direto no "banco" um pedido que já passou por um estado qualquer. */
    private PendingAction row(Long systemId, PendingKind kind, PendingStatus status, String payload, LocalDateTime expiresAt) {
        PendingAction a = new PendingAction();
        a.setSystemId(systemId);
        a.setKind(kind);
        a.setSummary("resumo");
        a.setPayload(payload);
        a.setStatus(status);
        a.setExpiresAt(expiresAt);
        pending.persist(a);
        return a;
    }

    private PendingAction auditRow(Long systemId, PendingStatus status, LocalDateTime expiresAt) {
        return row(systemId, PendingKind.START_AUDIT, status, "{\"branch\":\"main\"}", expiresAt);
    }

    private PendingAction suppressRow(Long systemId, Long findingId, PendingStatus status) {
        return row(systemId, PendingKind.SUPPRESS_FINDING, status,
                "{\"findingId\":" + findingId + ",\"reason\":\"FALSE_POSITIVE\",\"justification\":\"" + WHY + "\"}",
                LocalDateTime.now().plusMinutes(30));
    }

    private static String message(Runnable r) {
        return assertThrows(IllegalArgumentException.class, r::run).getMessage();
    }

    private static AuditRun runWithId(long id) {
        AuditRun r = new AuditRun();
        r.setId(id);
        return r;
    }

    // ---- approve: só o que ainda vale ----

    @Test
    void approveDePedidoVencidoFalhaENadaExecuta() {
        PendingAction a = auditRow(SYS, PendingStatus.PENDING, LocalDateTime.now().minusMinutes(1));
        requests.answer = Optional.of(runWithId(55));

        String msg = message(() -> service.approve(SYS, a.getId()));

        assertEquals("Este pedido perdeu a validade. Peça de novo.", msg);
        assertTrue(requests.calls.isEmpty());
        assertEquals(PendingStatus.PENDING, a.getStatus());
        assertNull(a.getDecidedAt());
    }

    @Test
    void approveComValidadeQueAcabouDeVencerFalha() {
        PendingAction a = auditRow(SYS, PendingStatus.PENDING, LocalDateTime.now().minusNanos(1));
        assertEquals("Este pedido perdeu a validade. Peça de novo.", message(() -> service.approve(SYS, a.getId())));
    }

    @Test
    void approveDePedidoJaDecididoFalhaEmQualquerEstadoFinal() {
        LocalDateTime valid = LocalDateTime.now().plusMinutes(30);
        for (PendingStatus status : Set.of(PendingStatus.APPROVED, PendingStatus.REJECTED, PendingStatus.EXPIRED)) {
            PendingAction a = auditRow(SYS, status, valid);
            requests.answer = Optional.of(runWithId(55));

            assertEquals("Este pedido já foi decidido.", message(() -> service.approve(SYS, a.getId())), status.name());
            assertEquals(status, a.getStatus());
        }
        assertTrue(requests.calls.isEmpty());
    }

    @Test
    void rejectDePedidoVencidoOuJaDecididoTambemFalha() {
        PendingAction vencido = auditRow(SYS, PendingStatus.PENDING, LocalDateTime.now().minusMinutes(1));
        PendingAction aprovado = auditRow(SYS, PendingStatus.APPROVED, LocalDateTime.now().plusMinutes(30));

        assertEquals("Este pedido perdeu a validade. Peça de novo.", message(() -> service.reject(SYS, vencido.getId())));
        assertEquals("Este pedido já foi decidido.", message(() -> service.reject(SYS, aprovado.getId())));
        assertEquals(PendingStatus.PENDING, vencido.getStatus());
        assertEquals(PendingStatus.APPROVED, aprovado.getStatus());
    }

    @Test
    void pedidoDeOutroSistemaOuInexistenteDaNaoEncontradoEmTodaOperacao() {
        PendingAction doOutro = auditRow(OTHER, PendingStatus.PENDING, LocalDateTime.now().plusMinutes(30));
        Long id = doOutro.getId();

        assertEquals("Pedido não encontrado.", message(() -> service.approve(SYS, id)));
        assertEquals("Pedido não encontrado.", message(() -> service.reject(SYS, id)));
        assertEquals("Pedido não encontrado.", message(() -> service.reopen(SYS, id)));
        assertEquals("Pedido não encontrado.", message(() -> service.undo(SYS, id)));
        assertEquals("Pedido não encontrado.", message(() -> service.approve(SYS, 999L)));
        assertEquals(PendingStatus.PENDING, doOutro.getStatus());
        assertTrue(requests.calls.isEmpty());
    }

    @Test
    void approveDeIniciarAuditoriaChamaOServicoComABrancheDoPedidoERegistraOResultado() {
        PendingAction a = service.requestStartAudit(SYS, "release/1.0");
        requests.answer = Optional.of(runWithId(55));

        PendingAction done = service.approve(SYS, a.getId());

        assertSame(a, done);
        assertEquals(List.of("1|release/1.0|claude-aprovado"), requests.calls);
        assertEquals(PendingStatus.APPROVED, done.getStatus());
        assertEquals(55L, done.getResultAuditRunId());
        assertEquals("Auditoria #55 iniciada.", done.getResultNote());
        assertNotNull(done.getDecidedAt());
    }

    @Test
    void approveComAuditoriaEmAndamentoFalhaEOPedidoContinuaPendente() {
        PendingAction a = service.requestStartAudit(SYS, "main");
        requests.answer = Optional.empty();

        assertEquals("Já há uma auditoria em andamento neste sistema e branch.", message(() -> service.approve(SYS, a.getId())));

        assertEquals(PendingStatus.PENDING, a.getStatus());
        assertNull(a.getDecidedAt());
        assertNull(a.getResultAuditRunId());
    }

    @Test
    void approveComPayloadIlegivelFalha() {
        PendingAction a = row(SYS, PendingKind.START_AUDIT, PendingStatus.PENDING, "{isto não é json",
                LocalDateTime.now().plusMinutes(30));

        assertEquals("Pedido ilegível.", message(() -> service.approve(SYS, a.getId())));
        assertEquals(PendingStatus.PENDING, a.getStatus());
        assertTrue(requests.calls.isEmpty());
    }

    @Test
    void approveDeSuprimirCriaASupressaoDeNoventaDiasComJustificativaDoPedido() {
        ownFinding(100L);
        PendingAction a = service.requestSuppress(SYS, 100L, "FALSE_POSITIVE", WHY);
        LocalDateTime antes = LocalDateTime.now();

        PendingAction done = service.approve(SYS, a.getId());

        assertEquals(List.of(100L), lifecycle.suppressedFindings);
        SuppressRequest sent = lifecycle.requests.get(0);
        assertEquals(SuppressionReason.FALSE_POSITIVE, sent.reason());
        assertEquals(WHY, sent.justification());
        assertEquals("Claude (aprovado por uma pessoa)", sent.createdBy());
        long dias = Duration.between(antes, sent.expiresAt()).toDays();
        assertTrue(dias == 89 || dias == 90, "validade de 90 dias, veio " + dias);
        assertEquals(PendingStatus.APPROVED, done.getStatus());
        assertEquals(lifecycle.suppressions.get(0).getId(), done.getResultSuppressionId());
        assertEquals("Achado suprimido por 90 dias.", done.getResultNote());
        assertNotNull(done.getDecidedAt());
    }

    @Test
    void approveDeSuprimirFalhaSeOAchadoSaiuDaUltimaAuditoriaENaoSuprime() {
        ownFinding(100L);
        PendingAction a = service.requestSuppress(SYS, 100L, "FALSE_POSITIVE", WHY);
        runs.latestBySystem.put(SYS, List.of(completedRun(11L, SYS))); // saiu uma auditoria nova

        assertEquals("Achado não encontrado na última auditoria deste sistema.", message(() -> service.approve(SYS, a.getId())));

        assertTrue(lifecycle.suppressedFindings.isEmpty());
        assertEquals(PendingStatus.PENDING, a.getStatus());
    }

    // ---- reject / reopen ----

    @Test
    void rejectMarcaRecusadoComNota() {
        PendingAction a = service.requestStartAudit(SYS, "main");

        PendingAction done = service.reject(SYS, a.getId());

        assertEquals(PendingStatus.REJECTED, done.getStatus());
        assertEquals("Recusado por uma pessoa.", done.getResultNote());
        assertNotNull(done.getDecidedAt());
        assertTrue(requests.calls.isEmpty());
    }

    @Test
    void reopenSoVoltaPedidoRecusadoComValidadeNovaELimpaADecisao() {
        PendingAction a = service.requestStartAudit(SYS, "main");
        service.reject(SYS, a.getId());
        a.setExpiresAt(LocalDateTime.now().minusHours(3));
        LocalDateTime antes = LocalDateTime.now();

        PendingAction done = service.reopen(SYS, a.getId());

        assertEquals(PendingStatus.PENDING, done.getStatus());
        assertNull(done.getDecidedAt());
        assertNull(done.getResultNote());
        assertFalse(done.getExpiresAt().isBefore(antes.plus(PendingActionRules.TTL)));
    }

    @Test
    void reopenDePedidoVencidoOuAprovadoFalha() {
        PendingAction vencido = auditRow(SYS, PendingStatus.EXPIRED, LocalDateTime.now().minusHours(2));
        PendingAction aprovado = auditRow(SYS, PendingStatus.APPROVED, LocalDateTime.now().plusMinutes(30));

        assertEquals("Só um pedido recusado pode ser reaberto.", message(() -> service.reopen(SYS, vencido.getId())));
        assertEquals("Só um pedido recusado pode ser reaberto.", message(() -> service.reopen(SYS, aprovado.getId())));
    }

    @Test
    void reopenComOTetoDePendentesCheioFalha() {
        PendingAction recusado = auditRow(SYS, PendingStatus.REJECTED, LocalDateTime.now().plusMinutes(30));
        for (int i = 0; i < PendingActionRules.MAX_PENDING_PER_SYSTEM; i++) {
            auditRow(SYS, PendingStatus.PENDING, LocalDateTime.now().plusMinutes(30));
        }

        String msg = message(() -> service.reopen(SYS, recusado.getId()));

        assertTrue(msg.startsWith("Há 5 pedidos esperando aprovação"), msg);
        assertEquals(PendingStatus.REJECTED, recusado.getStatus());
    }

    // ---- ownFinding: só o achado da última auditoria concluída do sistema ----

    @Test
    void requestSuppressAceitaAchadoDaUltimaAuditoriaEMontaOResumoEOPayload() throws Exception {
        ownFinding(100L);

        PendingAction a = service.requestSuppress(SYS, 100L, "FALSE_POSITIVE", WHY);

        assertEquals(PendingKind.SUPPRESS_FINDING, a.getKind());
        assertEquals(PendingStatus.PENDING, a.getStatus());
        assertEquals("Suprimir como falso positivo por 90 dias: java-sqli em src/A.java (Injeção de SQL)", a.getSummary());
        var p = JsonMappers.padrao().readTree(a.getPayload());
        assertEquals(100L, p.path("findingId").asLong(0L));
        assertEquals("FALSE_POSITIVE", p.path("reason").asString(""));
        assertEquals(WHY, p.path("justification").asString(""));
        assertEquals(1, pending.rows.size());
    }

    @Test
    void requestSuppressNormalizaAForaDoMotivoEAJustificativa() {
        ownFinding(100L);

        PendingAction a = service.requestSuppress(SYS, 100L, "  false_positive ", "   " + WHY + "   ");

        assertTrue(a.getPayload().contains("\"justification\":\"" + WHY + "\""), a.getPayload());
        assertTrue(a.getPayload().contains("\"reason\":\"FALSE_POSITIVE\""), a.getPayload());
    }

    @Test
    void requestSuppressUsaPlaceholdersQuandoOAchadoNaoTemRegraCaminhoNemTitulo() {
        finding(101L, latestRun, null, null, null);

        PendingAction a = service.requestSuppress(SYS, 101L, "FALSE_POSITIVE", WHY);

        assertEquals("Suprimir como falso positivo por 90 dias: achado em ? (sem título)", a.getSummary());
    }

    @Test
    void requestSuppressRecusaAchadoDeAuditoriaAntigaQueNaoEAUltima() {
        finding(102L, completedRun(9L, SYS), "r", "A.java", "t"); // run 9 não é a última (10)

        assertEquals("Achado não encontrado na última auditoria deste sistema.",
                message(() -> service.requestSuppress(SYS, 102L, "FALSE_POSITIVE", WHY)));
        assertTrue(pending.rows.isEmpty());
    }

    @Test
    void requestSuppressRecusaAchadoDeOutroSistemaMesmoQueSejaDaUltimaDele() {
        AuditRun runDoOutro = completedRun(20L, OTHER);
        runs.latestBySystem.put(OTHER, List.of(runDoOutro));
        finding(103L, runDoOutro, "r", "B.java", "t");

        assertEquals("Achado não encontrado na última auditoria deste sistema.",
                message(() -> service.requestSuppress(SYS, 103L, "FALSE_POSITIVE", WHY)));
    }

    @Test
    void requestSuppressRecusaAchadoInexistenteNuloOuSemAuditoria() {
        finding(104L, null, "r", "A.java", "t");

        assertEquals("Achado não encontrado na última auditoria deste sistema.",
                message(() -> service.requestSuppress(SYS, 999L, "FALSE_POSITIVE", WHY)));
        assertEquals("Achado não encontrado na última auditoria deste sistema.",
                message(() -> service.requestSuppress(SYS, null, "FALSE_POSITIVE", WHY)));
        assertEquals("Achado não encontrado na última auditoria deste sistema.",
                message(() -> service.requestSuppress(SYS, 104L, "FALSE_POSITIVE", WHY)));
    }

    @Test
    void requestSuppressSemNenhumaAuditoriaConcluidaRecusa() {
        ownFinding(100L);
        runs.latestBySystem.put(SYS, List.of());

        assertEquals("Achado não encontrado na última auditoria deste sistema.",
                message(() -> service.requestSuppress(SYS, 100L, "FALSE_POSITIVE", WHY)));
    }

    // ---- requestSuppress: motivo e justificativa ----

    @Test
    void requestSuppressRejeitaMotivoInvalidoAntesDeOlharOAchado() {
        for (String reason : new String[]{"NAO_EXISTE", "", "   ", null}) {
            assertEquals("Motivo inválido: use FALSE_POSITIVE.",
                    message(() -> service.requestSuppress(SYS, 999L, reason, WHY)), String.valueOf(reason));
        }
        assertTrue(pending.rows.isEmpty());
    }

    @Test
    void requestSuppressRejeitaMotivoQueExisteMasOClaudeNaoPodePedir() {
        ownFinding(100L);

        for (String reason : new String[]{"ACCEPTED_RISK", "WONT_FIX"}) {
            assertEquals("O Claude só pode pedir supressão como FALSE_POSITIVE.",
                    message(() -> service.requestSuppress(SYS, 100L, reason, WHY)), reason);
        }
        assertTrue(pending.rows.isEmpty());
    }

    @Test
    void requestSuppressRejeitaJustificativaCurtaLongaOuNula() {
        ownFinding(100L);

        assertEquals("Explique o motivo em pelo menos 10 caracteres.",
                message(() -> service.requestSuppress(SYS, 100L, "FALSE_POSITIVE", "curto")));
        assertEquals("Explique o motivo em pelo menos 10 caracteres.",
                message(() -> service.requestSuppress(SYS, 100L, "FALSE_POSITIVE", null)));
        assertEquals("A justificativa passa de 1000 caracteres.",
                message(() -> service.requestSuppress(SYS, 100L, "FALSE_POSITIVE", "x".repeat(1001))));
        assertTrue(pending.rows.isEmpty());
    }

    @Test
    void requestSuppressAceitaJustificativaNoLimiteDeMilCaracteres() {
        ownFinding(100L);

        PendingAction a = service.requestSuppress(SYS, 100L, "FALSE_POSITIVE", "x".repeat(1000));

        assertEquals(PendingStatus.PENDING, a.getStatus());
    }

    @Test
    void requestSuppressDeSistemaInexistenteFalha() {
        assertEquals("Sistema não encontrado.", message(() -> service.requestSuppress(99L, 100L, "FALSE_POSITIVE", WHY)));
        assertEquals("Sistema não encontrado.", message(() -> service.requestStartAudit(99L, "main")));
    }

    // ---- requestStartAudit ----

    @Test
    void requestStartAuditSemBranchUsaAAgendadaDoSistemaEDepoisMain() throws Exception {
        systems.rows.get(SYS).setScheduledBranch("develop");

        PendingAction daAgenda = service.requestStartAudit(SYS, "  ");
        PendingAction padrao = service.requestStartAudit(OTHER, null);

        assertEquals("develop", JsonMappers.padrao().readTree(daAgenda.getPayload()).path("branch").asString(""));
        assertEquals("main", JsonMappers.padrao().readTree(padrao.getPayload()).path("branch").asString(""));
        assertEquals("Iniciar uma auditoria de Sistema Um na branch develop", daAgenda.getSummary());
    }

    @Test
    void requestStartAuditRecusaBranchPerigosa() {
        for (String branch : new String[]{"-rf", "a..b", "feature/", "x.lock", "com espaço", "a;b", "x".repeat(201)}) {
            assertTrue(message(() -> service.requestStartAudit(SYS, branch)).startsWith("Branch inválido"), branch);
        }
        assertTrue(pending.rows.isEmpty());
    }

    // ---- create: teto de pendentes, duplicado, resumo ----

    @Test
    void createRespeitaOTetoDePendentesPorSistema() {
        for (int i = 0; i < PendingActionRules.MAX_PENDING_PER_SYSTEM; i++) {
            service.requestStartAudit(SYS, "b" + i);
        }

        String msg = message(() -> service.requestStartAudit(SYS, "b-extra"));

        assertEquals("Há 5 pedidos esperando aprovação: uma pessoa precisa decidir antes de novos pedidos.", msg);
        assertEquals(5, pending.rows.size());
        // o teto é por sistema: outro sistema segue livre
        assertEquals(PendingStatus.PENDING, service.requestStartAudit(OTHER, "b-extra").getStatus());
    }

    @Test
    void createVenceOsExpiradosAntesDeContarEPassaDoTeto() {
        List<PendingAction> velhos = new ArrayList<>();
        for (int i = 0; i < PendingActionRules.MAX_PENDING_PER_SYSTEM; i++) {
            velhos.add(auditRow(SYS, PendingStatus.PENDING, LocalDateTime.now().minusMinutes(5)));
        }

        PendingAction nova = service.requestStartAudit(SYS, "main");

        assertEquals(PendingStatus.PENDING, nova.getStatus());
        assertTrue(velhos.stream().allMatch(a -> a.getStatus() == PendingStatus.EXPIRED));
        assertEquals(1, pending.pendingCount(SYS));
    }

    @Test
    void decidirUmPedidoLiberaUmLugarNoTeto() {
        List<PendingAction> feitos = new ArrayList<>();
        for (int i = 0; i < PendingActionRules.MAX_PENDING_PER_SYSTEM; i++) {
            feitos.add(service.requestStartAudit(SYS, "b" + i));
        }
        service.reject(SYS, feitos.get(0).getId());

        assertEquals(PendingStatus.PENDING, service.requestStartAudit(SYS, "b-novo").getStatus());
    }

    @Test
    void createRecusaPedidoIgualAUmPendenteMasAceitaDepoisDeDecidido() {
        PendingAction primeiro = service.requestStartAudit(SYS, "main");

        assertEquals("Já existe um pedido igual esperando aprovação.", message(() -> service.requestStartAudit(SYS, "main")));
        assertEquals(1, pending.rows.size());
        // outra branch, e o mesmo pedido em outro sistema, não são duplicados
        service.requestStartAudit(SYS, "develop");
        service.requestStartAudit(OTHER, "main");

        service.reject(SYS, primeiro.getId());
        assertEquals(PendingStatus.PENDING, service.requestStartAudit(SYS, "main").getStatus());
    }

    @Test
    void createRecusaSuprimirDuplicadoDoMesmoAchadoMasNaoDeOutro() {
        ownFinding(100L);
        ownFinding(101L);
        service.requestSuppress(SYS, 100L, "FALSE_POSITIVE", WHY);

        assertEquals("Já existe um pedido igual esperando aprovação.",
                message(() -> service.requestSuppress(SYS, 100L, "FALSE_POSITIVE", WHY)));
        assertEquals(PendingStatus.PENDING, service.requestSuppress(SYS, 101L, "FALSE_POSITIVE", WHY).getStatus());
    }

    @Test
    void createDefineValidadeDeUmaHora() {
        LocalDateTime antes = LocalDateTime.now();

        PendingAction a = service.requestStartAudit(SYS, "main");

        assertEquals(a.getCreatedAt().plus(PendingActionRules.TTL), a.getExpiresAt());
        assertFalse(a.getCreatedAt().isBefore(antes));
    }

    @Test
    void createCortaOResumoEm600CaracteresMasNaoMexeNoQueCabe() {
        ownFinding(100L);
        String titulo = "T".repeat(900);
        findings.rows.get(100L).setTitle(titulo);
        systems.rows.get(OTHER).setName("N".repeat(700));

        PendingAction longo = service.requestSuppress(SYS, 100L, "FALSE_POSITIVE", WHY);
        PendingAction nomeLongo = service.requestStartAudit(OTHER, "main");
        PendingAction curto = service.requestStartAudit(SYS, "main");

        assertEquals(600, longo.getSummary().length());
        assertTrue(longo.getSummary().startsWith("Suprimir como falso positivo por 90 dias: java-sqli em src/A.java (TTT"));
        assertEquals(600, nomeLongo.getSummary().length());
        assertTrue(nomeLongo.getSummary().startsWith("Iniciar uma auditoria de NNN"));
        assertEquals("Iniciar uma auditoria de Sistema Um na branch main", curto.getSummary());
    }

    @Test
    void createDeixaOResumoDe600CaracteresExatosIntacto() {
        ownFinding(100L);
        String prefixo = "Suprimir como falso positivo por 90 dias: java-sqli em src/A.java (";
        int sobra = 600 - prefixo.length() - 1; // o ")" final
        findings.rows.get(100L).setTitle("T".repeat(sobra));

        PendingAction a = service.requestSuppress(SYS, 100L, "FALSE_POSITIVE", WHY);

        assertEquals(600, a.getSummary().length());
        assertTrue(a.getSummary().endsWith("T)"), "o fecha-parênteses não pode ser cortado");
    }

    // ---- undo ----

    private PendingAction approvedSuppression() {
        ownFinding(100L);
        PendingAction a = service.requestSuppress(SYS, 100L, "FALSE_POSITIVE", WHY);
        return service.approve(SYS, a.getId());
    }

    @Test
    void undoRemoveASupressaoQueOPedidoCriou() {
        PendingAction a = approvedSuppression();
        Long suppressionId = a.getResultSuppressionId();

        PendingAction done = service.undo(SYS, a.getId());

        assertEquals(List.of(suppressionId), lifecycle.removed);
        assertTrue(lifecycle.suppressions.isEmpty());
        assertEquals("Supressão desfeita por uma pessoa: o achado voltou a contar.", done.getResultNote());
        assertNotNull(done.getUndoneAt());
        assertEquals(PendingStatus.APPROVED, done.getStatus());
    }

    @Test
    void undoComASupressaoJaRemovidaNaoFalhaEApenasRegistra() {
        PendingAction a = approvedSuppression();
        lifecycle.suppressions.clear(); // alguém tirou na tela de supressões

        PendingAction done = service.undo(SYS, a.getId());

        assertTrue(lifecycle.removed.isEmpty(), "não pode tentar remover o que já não existe");
        assertEquals("A supressão já tinha sido removida: o achado já contava de novo.", done.getResultNote());
        assertNotNull(done.getUndoneAt());
    }

    @Test
    void undoDuasVezesFalhaNaSegunda() {
        PendingAction a = approvedSuppression();
        service.undo(SYS, a.getId());

        assertEquals("Este pedido já foi desfeito.", message(() -> service.undo(SYS, a.getId())));
        assertEquals(1, lifecycle.removed.size());
    }

    @Test
    void undoSoValeParaPedidoAprovadoDeSuprimirComSupressaoGuardada() {
        PendingAction pendente = suppressRow(SYS, 100L, PendingStatus.PENDING);
        PendingAction auditoria = auditRow(SYS, PendingStatus.APPROVED, LocalDateTime.now().plusMinutes(30));
        PendingAction semId = suppressRow(SYS, 100L, PendingStatus.APPROVED); // aprovado antes de guardar o id

        assertEquals("Só um pedido aprovado pode ser desfeito.", message(() -> service.undo(SYS, pendente.getId())));
        assertEquals("A auditoria já começou: não dá para desfazer.", message(() -> service.undo(SYS, auditoria.getId())));
        assertTrue(message(() -> service.undo(SYS, semId.getId())).startsWith("Este pedido foi aprovado antes"));
        assertTrue(lifecycle.removed.isEmpty());
        assertNull(pendente.getUndoneAt());
    }

    // ---- recent ----

    @Test
    void recentMarcaComoVencidosSoOsPendentesQuePassaramDaValidade() {
        LocalDateTime passou = LocalDateTime.now().minusMinutes(1);
        LocalDateTime vale = LocalDateTime.now().plusMinutes(30);
        PendingAction vencido = auditRow(SYS, PendingStatus.PENDING, passou);
        PendingAction valido = auditRow(SYS, PendingStatus.PENDING, vale);
        PendingAction aprovadoAntigo = auditRow(SYS, PendingStatus.APPROVED, passou);
        PendingAction recusadoAntigo = auditRow(SYS, PendingStatus.REJECTED, passou);
        PendingAction doOutro = auditRow(OTHER, PendingStatus.PENDING, passou);

        List<PendingAction> list = service.recent(SYS, 10);

        assertEquals(Set.of(vencido.getId(), valido.getId(), aprovadoAntigo.getId(), recusadoAntigo.getId()),
                list.stream().map(PendingAction::getId).collect(Collectors.toSet()));
        assertEquals(PendingStatus.EXPIRED, vencido.getStatus());
        assertNotNull(vencido.getDecidedAt());
        assertEquals("Perdeu a validade sem decisão.", vencido.getResultNote());
        assertEquals(PendingStatus.PENDING, valido.getStatus());
        assertNull(valido.getDecidedAt());
        assertEquals(PendingStatus.APPROVED, aprovadoAntigo.getStatus());
        assertEquals(PendingStatus.REJECTED, recusadoAntigo.getStatus());
        assertEquals(PendingStatus.PENDING, doOutro.getStatus(), "só olha o sistema pedido");
    }

    @Test
    void recentDepoisDeVencidoOApproveDizQueJaFoiDecidido() {
        PendingAction vencido = auditRow(SYS, PendingStatus.PENDING, LocalDateTime.now().minusMinutes(1));
        service.recent(SYS, 10);

        assertEquals("Este pedido já foi decidido.", message(() -> service.approve(SYS, vencido.getId())));
    }

    @Test
    void recentLimitaEntreUmECinquenta() {
        for (int i = 0; i < 60; i++) {
            auditRow(SYS, PendingStatus.REJECTED, LocalDateTime.now().plusMinutes(30));
        }

        assertEquals(1, service.recent(SYS, 0).size());
        assertEquals(1, service.recent(SYS, -5).size());
        assertEquals(7, service.recent(SYS, 7).size());
        assertEquals(50, service.recent(SYS, 1000).size());
    }

    @Test
    void recentSemPedidosDevolveListaVazia() {
        assertTrue(service.recent(SYS, 10).isEmpty());
    }

    // ---- remoção do sistema ----

    @Test
    void purgeApagaSoOsPedidosDoSistemaRemovido() {
        auditRow(SYS, PendingStatus.PENDING, LocalDateTime.now().plusMinutes(30));
        auditRow(SYS, PendingStatus.APPROVED, LocalDateTime.now().plusMinutes(30));
        PendingAction doOutro = auditRow(OTHER, PendingStatus.PENDING, LocalDateTime.now().plusMinutes(30));

        service.onSystemRemoval(new SystemRemoval(SYS));

        assertEquals(List.of(SYS), pending.deletedFor);
        assertEquals(List.of(doOutro), pending.rows);
    }
}
