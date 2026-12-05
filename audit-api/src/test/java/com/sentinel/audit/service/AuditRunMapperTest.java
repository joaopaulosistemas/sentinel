package com.sentinel.audit.service;

import com.sentinel.audit.dto.AuditDiffResponse;
import com.sentinel.audit.dto.AuditProgressDto;
import com.sentinel.audit.dto.AuditRunResponse;
import com.sentinel.audit.dto.FindingResponse;
import com.sentinel.audit.model.AuditRun;
import com.sentinel.audit.model.AuditStatus;
import com.sentinel.audit.model.AuditedSystem;
import com.sentinel.audit.model.RiskScore;
import com.sentinel.audit.model.Severity;
import com.sentinel.audit.repository.FindingRepository;
import jakarta.enterprise.inject.Vetoed;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Resposta da auditoria: nota por dimensão, variação da nota e novos/resolvidos em relação à anterior. */
class AuditRunMapperTest {

    /** Contagem por severidade sem banco. */
    @Vetoed // fora do CDI: herda de um bean e, sem isto, o Quarkus acusa dependência ambígua
    static final class FakeFindings extends FindingRepository {
        Map<Severity, Long> counts = new EnumMap<>(Severity.class);

        @Override
        public Map<Severity, Long> countBySeverityForRun(Long auditRunId) {
            return counts;
        }
    }

    /** Andamento sem banco: devolve o que o teste definir. */
    @Vetoed // fora do CDI: herda de um bean e, sem isto, o Quarkus acusa dependência ambígua
    static final class FakeProgress extends AuditProgressTracker {
        AuditProgressDto snapshot;
        final List<Long> asked = new ArrayList<>();

        @Override
        public Optional<AuditProgressDto> snapshot(Long auditId) {
            asked.add(auditId);
            return Optional.ofNullable(snapshot);
        }
    }

    /** Comparação com a anterior sem banco: devolve o diff do teste ou lança o erro do teste. */
    @Vetoed // fora do CDI: herda de um bean e, sem isto, o Quarkus acusa dependência ambígua
    static final class FakeLifecycle extends FindingLifecycleService {
        AuditDiffResponse diff;
        RuntimeException error;
        int calls;

        @Override
        public AuditDiffResponse diff(Long auditId) {
            calls++;
            if (error != null) {
                throw error;
            }
            return diff;
        }
    }

    private AuditRunMapper mapper;
    private FakeFindings findings;
    private FakeProgress progress;
    private FakeLifecycle lifecycle;

    @BeforeEach
    void setUp() {
        findings = new FakeFindings();
        progress = new FakeProgress();
        lifecycle = new FakeLifecycle();
        mapper = new AuditRunMapper();
        mapper.findingRepository = findings;
        mapper.progressTracker = progress;
        mapper.lifecycleService = lifecycle;
    }

    private static AuditRun run(AuditStatus status) {
        AuditedSystem system = new AuditedSystem();
        system.setId(7L);
        system.setName("pagamentos");
        AuditRun r = new AuditRun();
        r.setId(42L);
        r.setSystem(system);
        r.setStatus(status);
        r.setBranch("main");
        return r;
    }

    private static RiskScore score(double overall, double security, double quality, double architecture,
                                   double dependencies, double observability, Double performance) {
        RiskScore s = new RiskScore();
        s.setOverall(overall);
        s.setSecurity(security);
        s.setQuality(quality);
        s.setArchitecture(architecture);
        s.setDependencies(dependencies);
        s.setObservability(observability);
        s.setPerformance(performance);
        return s;
    }

    private static List<FindingResponse> nulls(int n) {
        return new ArrayList<>(Collections.nCopies(n, (FindingResponse) null));
    }

    @Test
    void notaDeCadaDimensaoVaiParaOCampoCerto() {
        AuditRun r = run(AuditStatus.COMPLETED);
        r.setRiskScore(score(71.5, 60.0, 80.0, 90.0, 55.0, 40.0, 33.0));

        AuditRunResponse resp = mapper.toResponse(r);

        assertEquals(71.5, resp.riskScore().overall());
        assertEquals(60.0, resp.riskScore().security());
        assertEquals(80.0, resp.riskScore().quality());
        assertEquals(90.0, resp.riskScore().architecture());
        assertEquals(55.0, resp.riskScore().dependencies());
        assertEquals(40.0, resp.riskScore().observability());
        assertEquals(33.0, resp.riskScore().performance());
    }

    @Test
    void semNotaCalculadaARespostaNaoInventaNota() {
        AuditRun r = run(AuditStatus.FAILED);
        r.setErrorMessage("IOException: disco cheio");

        AuditRunResponse resp = mapper.toResponse(r, true);

        assertNull(resp.riskScore());
        assertEquals("IOException: disco cheio", resp.errorMessage());
        assertEquals(0, lifecycle.calls, "auditoria que falhou não é comparada com a anterior");
    }

    @Test
    void auditoriaAntigaSemNotaDeDesempenhoMantemONulo() {
        AuditRun r = run(AuditStatus.COMPLETED);
        r.setRiskScore(score(50.0, 50.0, 50.0, 50.0, 50.0, 50.0, null));

        assertNull(mapper.toResponse(r).riskScore().performance());
    }

    @Test
    void totalDeAchadosESomaDasSeveridadesEOResumoVemDoRepositorio() {
        findings.counts.put(Severity.CRITICAL, 2L);
        findings.counts.put(Severity.HIGH, 3L);
        findings.counts.put(Severity.LOW, 10L);

        AuditRunResponse resp = mapper.toResponse(run(AuditStatus.COMPLETED));

        assertEquals(15L, resp.totalFindings());
        assertSame(findings.counts, resp.findingsSummary());
    }

    @Test
    void semAchadosOTotalEZero() {
        assertEquals(0L, mapper.toResponse(run(AuditStatus.COMPLETED)).totalFindings());
    }

    @Test
    void comComparacaoTrazVariacaoDaNotaNovosResolvidosEABase() {
        AuditRun r = run(AuditStatus.COMPLETED);
        r.setRiskScore(score(68.0, 60.0, 70.0, 70.0, 70.0, 70.0, 70.0));
        lifecycle.diff = new AuditDiffResponse(42L, 41L, true, 68.0, 72.5, -4.5, nulls(3), nulls(1), 9);

        AuditRunResponse resp = mapper.toResponse(r, true);

        assertEquals(-4.5, resp.scoreDelta());
        assertEquals(3, resp.newFindings());
        assertEquals(1, resp.resolvedFindings());
        assertEquals(41L, resp.previousAuditId());
        assertEquals(1, lifecycle.calls);
    }

    @Test
    void primeiraAuditoriaNaoTemVariacaoNemNovos() {
        lifecycle.diff = new AuditDiffResponse(42L, null, false, 68.0, null, null, nulls(5), List.of(), 0);

        AuditRunResponse resp = mapper.toResponse(run(AuditStatus.COMPLETED), true);

        assertNull(resp.scoreDelta());
        assertNull(resp.newFindings(), "sem base, 'novo' não quer dizer nada: fica nulo, não 5");
        assertNull(resp.resolvedFindings());
        assertNull(resp.previousAuditId());
    }

    @Test
    void falhaNaComparacaoNaoDerrubaAResposta() {
        AuditRun r = run(AuditStatus.COMPLETED);
        r.setRiskScore(score(80.0, 80.0, 80.0, 80.0, 80.0, 80.0, 80.0));
        lifecycle.error = new ResourceNotFoundException("Auditoria não encontrada: 42");

        AuditRunResponse resp = mapper.toResponse(r, true);

        assertNotNull(resp);
        assertEquals(80.0, resp.riskScore().overall(), "a nota continua na resposta");
        assertNull(resp.scoreDelta());
        assertNull(resp.newFindings());
        assertNull(resp.previousAuditId());
    }

    @Test
    void comparacaoNulaValeComoSemComparacao() {
        lifecycle.diff = null;

        AuditRunResponse resp = mapper.toResponse(run(AuditStatus.COMPLETED), true);

        assertEquals(1, lifecycle.calls);
        assertNull(resp.scoreDelta());
    }

    @Test
    void listaSemComparacaoNaoConsultaAAnterior() {
        lifecycle.diff = new AuditDiffResponse(42L, 41L, true, 68.0, 72.5, -4.5, nulls(3), nulls(1), 9);

        AuditRunResponse resp = mapper.toResponse(run(AuditStatus.COMPLETED));

        assertEquals(0, lifecycle.calls, "lista longa não paga o custo do diff");
        assertNull(resp.scoreDelta());
        assertNull(resp.newFindings());
    }

    @Test
    void auditoriaEmAndamentoTrazOAndamentoENaoComparaNota() {
        progress.snapshot = new AuditProgressDto(AuditProgressTracker.ANALISE, List.of(), List.of());
        lifecycle.diff = new AuditDiffResponse(42L, 41L, true, 68.0, 72.5, -4.5, nulls(3), nulls(1), 9);

        AuditRunResponse running = mapper.toResponse(run(AuditStatus.RUNNING), true);
        AuditRunResponse pending = mapper.toResponse(run(AuditStatus.PENDING), true);

        assertSame(progress.snapshot, running.progress());
        assertSame(progress.snapshot, pending.progress());
        assertEquals(0, lifecycle.calls, "nota parcial não é comparada");
        assertNull(running.scoreDelta());
    }

    @Test
    void auditoriaEncerradaNaoConsultaNemMostraAndamento() {
        progress.snapshot = new AuditProgressDto(AuditProgressTracker.RELATORIO, List.of(), List.of());

        assertNull(mapper.toResponse(run(AuditStatus.COMPLETED)).progress());
        assertNull(mapper.toResponse(run(AuditStatus.FAILED)).progress());
        assertNull(mapper.toResponse(run(AuditStatus.CANCELLED)).progress());
        assertTrue(progress.asked.isEmpty());
    }

    @Test
    void emAndamentoSemFotografiaDoAndamentoFicaNulo() {
        assertNull(mapper.toResponse(run(AuditStatus.RUNNING)).progress());
        assertEquals(List.of(42L), progress.asked);
    }

    @Test
    void camposDaAuditoriaEDoSistemaChegamNaResposta() {
        AuditRun r = run(AuditStatus.COMPLETED);
        r.setBaseRef("develop");
        r.setTriggeredBy("webhook");
        r.setCommitSha("abc123");
        r.setLinesOfCode(12_345L);
        r.getSystem().setProfile("  ");

        AuditRunResponse resp = mapper.toResponse(r);

        assertEquals(42L, resp.id());
        assertEquals(7L, resp.systemId());
        assertEquals("pagamentos", resp.systemName());
        assertEquals("main", resp.branch());
        assertEquals("develop", resp.baseRef());
        assertEquals(AuditStatus.COMPLETED, resp.status());
        assertEquals("webhook", resp.triggeredBy());
        assertEquals("abc123", resp.commitSha());
        assertEquals(12_345L, resp.linesOfCode());
        assertEquals("default", resp.profile(), "perfil em branco vale como o padrão");
    }

    @Test
    void auditoriaIncompletaAvisaQueANotaPodeEstarOtimista() {
        AuditRun r = run(AuditStatus.COMPLETED);
        r.setIncomplete(true);
        r.setIncompleteReasons("semgrep: PARCIAL\ntrivy: FALHOU");

        AuditRunResponse resp = mapper.toResponse(r);

        assertTrue(resp.incomplete());
        assertEquals(List.of("semgrep: PARCIAL", "trivy: FALHOU"), resp.incompleteReasons());
    }

    @Test
    void auditoriaCompletaNaoTemMotivoDeIncompleta() {
        AuditRunResponse resp = mapper.toResponse(run(AuditStatus.COMPLETED));

        assertFalse(resp.incomplete());
        assertEquals(List.of(), resp.incompleteReasons());
    }
}
