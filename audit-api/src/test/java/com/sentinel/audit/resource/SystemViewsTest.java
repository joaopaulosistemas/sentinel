package com.sentinel.audit.resource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sentinel.audit.dto.IsoTrendPoint;
import com.sentinel.audit.dto.SystemSummaryResponse;
import com.sentinel.audit.dto.TrendPoint;
import com.sentinel.audit.model.AuditRun;
import com.sentinel.audit.model.AuditStatus;
import com.sentinel.audit.model.AuditedSystem;
import com.sentinel.audit.model.Category;
import com.sentinel.audit.model.Finding;
import com.sentinel.audit.model.FindingStatus;
import com.sentinel.audit.model.RiskScore;
import com.sentinel.audit.model.Severity;
import com.sentinel.audit.service.FindingCatalog;
import com.sentinel.audit.service.FindingLifecycleService;
import com.sentinel.audit.service.RunCatalog;
import com.sentinel.audit.service.ScoringService;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** O resumo do sistema mostra o escopo da última auditoria concluída, não o ajuste de agora. */
class SystemViewsTest {

    private static AuditRun run(long id, AuditStatus status, double score, String disabledSides) {
        AuditRun r = new AuditRun();
        r.setId(id);
        r.setStatus(status);
        r.setDisabledSides(disabledSides);
        r.setCompletedAt(LocalDateTime.of(2026, 11, 1, 9, 0).plusDays(id));
        RiskScore rs = new RiskScore();
        rs.setOverall(score);
        r.setRiskScore(rs);
        return r;
    }

    private static SystemViews views(List<AuditRun> runs) {
        SystemViews v = new SystemViews();
        v.runCatalog = new RunCatalog() {
            @Override public List<AuditRun> bySystem(Long systemId) { return runs; }
        };
        v.findingCatalog = new FindingCatalog() {
            @Override public Map<Severity, Long> countBySeverity(Long auditRunId) { return Map.of(); }
        };
        return v;
    }

    private static AuditedSystem system() {
        AuditedSystem s = new AuditedSystem();
        s.setId(5L);
        s.setName("api");
        return s;
    }

    @Test
    void escopoVemDaUltimaAuditoriaConcluidaENaoDaEmAndamento() {
        SystemSummaryResponse r = views(List.of(
                run(3, AuditStatus.RUNNING, 0, "back"),
                run(2, AuditStatus.COMPLETED, 71.4, "front"),
                run(1, AuditStatus.COMPLETED, 60.0, ""))).summary(system());

        assertEquals(List.of("front"), r.disabledSides());
        assertEquals(71.4, r.lastAuditScore());
    }

    @Test
    void escopoVazioQuandoOsDoisLadosEstavamLigadosQuandoNuloOuSemAuditoria() {
        assertTrue(views(List.of(run(1, AuditStatus.COMPLETED, 80, ""))).summary(system()).disabledSides().isEmpty());
        assertTrue(views(List.of(run(1, AuditStatus.COMPLETED, 80, null))).summary(system()).disabledSides().isEmpty(),
                "auditoria anterior à funcionalidade: escopo desconhecido, sem selo");
        SystemSummaryResponse semAuditoria = views(List.of()).summary(system());
        assertNotNull(semAuditoria.disabledSides());
        assertTrue(semAuditoria.disabledSides().isEmpty());
    }

    @Test
    void escopoNaoMudaQuandoOAjusteDoSistemaMudaDepoisDaAuditoria() {
        AuditRun concluida = run(1, AuditStatus.COMPLETED, 75, "front");
        SystemViews v = views(List.of(concluida));
        AuditedSystem s = system();

        assertEquals(List.of("front"), v.summary(s).disabledSides());
        // o ajuste do sistema pode mudar a qualquer momento; o selo só muda quando uma nova auditoria concluir
        assertEquals(List.of("front"), v.summary(s).disabledSides());
    }

    private static Finding finding(Category category, Severity severity, FindingStatus status) {
        Finding f = new Finding();
        f.setCategory(category);
        f.setSeverity(severity);
        f.setStatus(status);
        return f;
    }

    /** Três pontos de tendência; a auditoria 2 não tem achado e por isso não aparece no mapa em lote. */
    private static SystemViews isoViews(List<Long> byRunCalls, List<Collection<Long>> byRunsCalls) {
        Map<Long, List<Finding>> findings = Map.of(
                1L, List.of(finding(Category.SECURITY, Severity.CRITICAL, FindingStatus.OPEN),
                        finding(Category.QUALITY, Severity.HIGH, FindingStatus.OPEN),
                        finding(Category.SECURITY, Severity.CRITICAL, FindingStatus.SUPPRESSED)),
                3L, List.of(finding(Category.PERFORMANCE, Severity.HIGH, FindingStatus.OPEN)));
        SystemViews v = new SystemViews();
        v.scoringService = new ScoringService();
        v.lifecycleService = new FindingLifecycleService() {
            @Override public List<TrendPoint> trend(Long systemId, int limit) {
                List<TrendPoint> points = new ArrayList<>();
                for (long id = 1; id <= 3; id++) {
                    points.add(new TrendPoint(id, "main", LocalDateTime.of(2026, 11, 1, 9, 0).plusDays(id),
                            null, null, null, null, null, null, null, Map.of()));
                }
                return points;
            }
        };
        v.runCatalog = new RunCatalog() {
            @Override public AuditRun require(Long id) {
                AuditRun r = run(id, AuditStatus.COMPLETED, 0, "");
                // Só a auditoria 3 é grande: o fator de tamanho (0,5) precisa continuar vindo dela.
                r.setLinesOfCode(id == 3 ? 80_000L : 1_000L);
                return r;
            }
        };
        v.findingCatalog = new FindingCatalog() {
            @Override public List<Finding> byRun(Long auditRunId) {
                byRunCalls.add(auditRunId);
                return findings.getOrDefault(auditRunId, List.of());
            }

            @Override public Map<Long, List<Finding>> byRuns(Collection<Long> auditRunIds) {
                byRunsCalls.add(List.copyOf(auditRunIds));
                return findings;
            }
        };
        return v;
    }

    @Test
    void tendenciaIsoLeOsAchadosDeTodosOsPontosNumaConsultaSo() {
        List<Long> byRunCalls = new ArrayList<>();
        List<Collection<Long>> byRunsCalls = new ArrayList<>();

        List<IsoTrendPoint> trend = isoViews(byRunCalls, byRunsCalls).isoTrend(5L, 3);

        assertEquals(List.of(), byRunCalls);
        assertEquals(List.of(List.of(1L, 2L, 3L)), byRunsCalls);
        assertEquals(List.of(1L, 2L, 3L), trend.stream().map(IsoTrendPoint::auditId).toList());
        assertEquals(List.of(92.5, 100.0, 98.8), trend.stream().map(IsoTrendPoint::notaPonderada).toList());
        assertEquals(notas(80, 90, 100, 100), trend.get(0).notas());
        assertEquals(notas(100, 100, 100, 100), trend.get(1).notas(), "ponto sem achados: nota cheia");
        assertEquals(notas(100, 100, 100, 95), trend.get(2).notas());
    }

    private static Map<String, Double> notas(double seguranca, double manutenibilidade, double confiabilidade,
                                             double desempenho) {
        return Map.of("security", seguranca, "maintainability", manutenibilidade,
                "reliability", confiabilidade, "performance-efficiency", desempenho);
    }
}
