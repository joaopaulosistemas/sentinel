package com.sentinel.audit.service;

import com.sentinel.audit.dto.HumanVerdictRequest;
import com.sentinel.audit.model.HumanVerdict;
import com.sentinel.audit.model.VerdictKind;
import com.sentinel.audit.repository.HumanVerdictRepository;
import com.sentinel.audit.service.HumanVerdictService.RuleVerdictSummary;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HumanVerdictServiceTest {

    /** Repositório em memória: o serviço só precisa de achar o item e persistir. */
    static class Memory extends HumanVerdictRepository {
        final List<HumanVerdict> rows = new ArrayList<>();

        @Override
        public Optional<HumanVerdict> findItem(String ruleId, String filePath, int lineNumber, String reviewer) {
            return rows.stream().filter(v -> v.getRuleId().equals(ruleId) && v.getFilePath().equals(filePath)
                    && v.getLineNumber() == lineNumber && v.getReviewer().equals(reviewer)).findFirst();
        }

        @Override
        public void persist(HumanVerdict v) {
            v.setId((long) rows.size() + 1);
            rows.add(v);
        }

        @Override
        public void delete(HumanVerdict v) {
            rows.remove(v);
        }

        @Override
        public List<HumanVerdict> findAllRecentFirst() {
            return rows;
        }
    }

    private static HumanVerdict v(String rule, VerdictKind kind) {
        HumanVerdict h = new HumanVerdict();
        h.setRuleId(rule);
        h.setVerdict(kind);
        return h;
    }

    private static HumanVerdictRequest req(VerdictKind kind, String reviewer, String note) {
        return new HumanVerdictRequest("sentinel-sql-injection", "src/A.java", 10, reviewer, kind, note);
    }

    private static HumanVerdictService service(Memory repo) {
        HumanVerdictService s = new HumanVerdictService();
        s.repository = repo;
        return s;
    }

    @Test
    void primeiroVeredito_criaALinhaComDataEObservacaoLimpa() {
        Memory repo = new Memory();
        HumanVerdict h = service(repo).save(req(VerdictKind.FALSE_POSITIVE, " maria ", "  constante de teste  "));
        assertEquals(1, repo.rows.size());
        assertEquals("maria", h.getReviewer());
        assertEquals("constante de teste", h.getNote());
        assertEquals(VerdictKind.FALSE_POSITIVE, h.getVerdict());
        assertTrue(h.getDecidedAt() != null);
    }

    @Test
    void mesmaPessoaNoMesmoAchado_atualizaEmVezDeDuplicar() {
        Memory repo = new Memory();
        HumanVerdictService s = service(repo);
        HumanVerdict primeiro = s.save(req(VerdictKind.UNSURE, "maria", null));
        HumanVerdict depois = s.save(req(VerdictKind.TRUE_POSITIVE, "maria", "conferi o código"));
        assertSame(primeiro, depois);
        assertEquals(1, repo.rows.size());
        assertEquals(VerdictKind.TRUE_POSITIVE, depois.getVerdict());
    }

    @Test
    void outraPessoaNoMesmoAchado_geraOutraLinha() {
        Memory repo = new Memory();
        HumanVerdictService s = service(repo);
        s.save(req(VerdictKind.TRUE_POSITIVE, "maria", null));
        s.save(req(VerdictKind.FALSE_POSITIVE, "joao", null));
        assertEquals(2, repo.rows.size());
    }

    @Test
    void observacaoEmBrancoViraNulo() {
        assertNull(service(new Memory()).save(req(VerdictKind.TRUE_POSITIVE, "maria", "   ")).getNote());
    }

    @Test
    void revisorSoComEspacos_eRecusado() {
        assertThrows(InvalidInputException.class, () -> service(new Memory()).save(req(VerdictKind.TRUE_POSITIVE, "   ", null)));
    }

    @Test
    void resumo_contaPorRegraIgnoraDuvidaNaTaxaEOrdenaPelaMaiorTaxa() {
        List<RuleVerdictSummary> r = HumanVerdictService.summarize(List.of(
                v("a", VerdictKind.TRUE_POSITIVE), v("a", VerdictKind.FALSE_POSITIVE), v("a", VerdictKind.UNSURE),
                v("b", VerdictKind.FALSE_POSITIVE), v("b", VerdictKind.FALSE_POSITIVE),
                v("c", VerdictKind.UNSURE)));
        assertEquals(List.of("b", "a", "c"), r.stream().map(RuleVerdictSummary::ruleId).toList());
        RuleVerdictSummary a = r.get(1);
        assertEquals(3, a.total());
        assertEquals(1, a.truePositive());
        assertEquals(1, a.falsePositive());
        assertEquals(1, a.unsure());
        assertEquals(0.5, a.falsePositiveRate(), 1e-9);
        assertEquals(1.0, r.get(0).falsePositiveRate(), 1e-9);
        assertEquals(0.0, r.get(2).falsePositiveRate(), 1e-9);
    }

    @Test
    void apagar_removeSoAlinhaDoProprioRevisor() {
        Memory repo = new Memory();
        HumanVerdictService s = service(repo);
        s.save(req(VerdictKind.TRUE_POSITIVE, "maria", null));
        s.save(req(VerdictKind.FALSE_POSITIVE, "joao", null));
        s.remove("sentinel-sql-injection", "src/A.java", 10, " maria ");
        assertEquals(1, repo.rows.size());
        assertEquals("joao", repo.rows.get(0).getReviewer());
    }

    @Test
    void apagarOQueNaoExiste_naoFazNadaENaoFalha() {
        Memory repo = new Memory();
        HumanVerdictService s = service(repo);
        s.save(req(VerdictKind.TRUE_POSITIVE, "maria", null));
        s.remove("outra-regra", "src/A.java", 10, "maria");
        s.remove("sentinel-sql-injection", "src/A.java", 99, "maria");
        assertEquals(1, repo.rows.size());
    }

    @Test
    void apagarSemIdentificarOAchado_eRecusado() {
        HumanVerdictService s = service(new Memory());
        assertThrows(InvalidInputException.class, () -> s.remove(null, "src/A.java", 10, "maria"));
        assertThrows(InvalidInputException.class, () -> s.remove("r", "  ", 10, "maria"));
        assertThrows(InvalidInputException.class, () -> s.remove("r", "src/A.java", 0, "maria"));
        assertThrows(InvalidInputException.class, () -> s.remove("r", "src/A.java", 10, ""));
    }

    private static HumanVerdictRequest reqItem(String ruleId, String filePath) {
        return new HumanVerdictRequest(ruleId, filePath, 10, "maria", VerdictKind.TRUE_POSITIVE, null);
    }

    @Test
    void regraEArquivoComEspacos_saoGravadosLimposEApagadosPeloNomeLimpo() {
        Memory repo = new Memory();
        HumanVerdictService s = service(repo);
        HumanVerdict h = s.save(reqItem(" r1 ", " src/A.java "));
        assertEquals("r1", h.getRuleId());
        assertEquals("src/A.java", h.getFilePath());
        s.remove("r1", "src/A.java", 10, "maria");
        assertTrue(repo.rows.isEmpty());
    }

    @Test
    void mesmaRegraComESemEspacos_atualizaAMesmaLinha() {
        Memory repo = new Memory();
        HumanVerdictService s = service(repo);
        s.save(reqItem("r1", "src/A.java"));
        s.save(reqItem("r1 ", "src/A.java "));
        assertEquals(1, repo.rows.size());
    }

    @Test
    void resumoSemVereditos_eVazio() {
        assertTrue(HumanVerdictService.summarize(List.of()).isEmpty());
    }
}
