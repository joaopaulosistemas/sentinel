package com.sentinel.audit.service;

import org.eclipse.microprofile.openapi.annotations.media.Schema;
import com.sentinel.audit.model.AuditRun;
import com.sentinel.audit.model.AuditedSystem;
import com.sentinel.audit.model.Category;
import com.sentinel.audit.model.Finding;
import com.sentinel.audit.model.FindingSuppression;
import com.sentinel.audit.model.SuppressionReason;
import com.sentinel.audit.repository.AuditRunRepository;
import com.sentinel.audit.repository.AuditedSystemRepository;
import com.sentinel.audit.repository.FindingRepository;
import com.sentinel.audit.repository.FindingSuppressionRepository;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Mede a qualidade das regras a partir das decisões do time: regra cujos findings viram "falso positivo"
 * com frequência é candidata a ser revista ou desligada.
 * <p>
 * Base de cálculo: os findings da última auditoria concluída de cada sistema (denominador) e as supressões
 * marcadas como {@code FALSE_POSITIVE} (numerador). Findings de dependência ficam de fora: um CVE não é uma regra.
 */
@ApplicationScoped
public class RuleQualityService {

    /** Contadores por regra: aceitos, recusados, pendentes. */
    private static final int COUNTERS_PER_RULE = 3;


    /** Amostra mínima para opinar: com poucos casos, 2 de 3 falsos positivos não diz nada. */
    public static final int MIN_SAMPLE = 5;
    /** A partir desta taxa de falso positivo a regra é marcada para revisão. */
    public static final double REVIEW_RATE = 0.4;

    /** Resultado por regra. {@code falsePositiveRate} vai de 0 a 1. */
    public record RuleQuality(@Schema(description = "Regra.") String ruleId, @Schema(description = "Analisador.") String tool, @Schema(description = "Achados no total.") long total, @Schema(description = "Marcados como falso positivo.") long falsePositive, @Schema(description = "Marcados como risco aceito.") long acceptedRisk,
                              @Schema(description = "Proporção de falsos positivos (0 a 1).") double falsePositiveRate, @Schema(description = "A regra precisa de revisão.") boolean needsReview) {}

    /** Findings de uma auditoria e as decisões do sistema (fingerprint -> motivo da supressão). */
    public record Snapshot(List<Finding> findings, Map<String, SuppressionReason> reasonByFingerprint) {}

    @Inject
    AuditedSystemRepository systemRepository;
    @Inject
    AuditRunRepository auditRunRepository;
    @Inject
    FindingRepository findingRepository;
    @Inject
    FindingSuppressionRepository suppressionRepository;

    /** Qualidade por regra, indexada pelo nome normalizado da regra (para consulta rápida durante a auditoria). */
    @jakarta.transaction.Transactional
    public Map<String, RuleQuality> byRule() {
        Map<String, RuleQuality> out = new HashMap<>();
        for (RuleQuality q : compute()) {
            out.put(q.ruleId(), q);
        }
        return out;
    }

    /** Abre a própria transação: os repositórios precisam de uma ativa. */
    @Transactional
    public List<RuleQuality> compute() {
        List<Snapshot> snapshots = new ArrayList<>();
        Map<Long, AuditRun> latestBySystem = auditRunRepository.findLatestCompletedBySystem();
        Map<Long, List<Finding>> findingsByRun = findingRepository.findByAuditRunIds(
                latestBySystem.values().stream().map(AuditRun::getId).toList());
        List<AuditedSystem> systems = systemRepository.listAll();
        Map<Long, List<FindingSuppression>> suppressionsBySystem = suppressionRepository.findBySystemIds(
                systems.stream().map(AuditedSystem::getId).toList());
        for (AuditedSystem system : systems) {
            AuditRun latest = latestBySystem.get(system.getId());
            if (latest == null) {
                continue;
            }
            Map<String, SuppressionReason> reasons = new HashMap<>();
            for (FindingSuppression s : suppressionsBySystem.getOrDefault(system.getId(), List.of())) {
                reasons.put(s.getFingerprint(), s.getReason());
            }
            snapshots.add(new Snapshot(findingsByRun.getOrDefault(latest.getId(), List.of()), reasons));
        }
        return compute(snapshots);
    }

    /** Parte pura do cálculo. */
    static List<RuleQuality> compute(List<Snapshot> snapshots) {
        Map<String, long[]> counts = new HashMap<>();       // [total, falsoPositivo, riscoAceito]
        Map<String, String> tools = new HashMap<>();
        for (Snapshot snap : snapshots) {
            for (Finding f : snap.findings()) {
                if (isCounted(f)) {
                    tally(f, snap, counts, tools);
                }
            }
        }
        List<RuleQuality> out = new ArrayList<>();
        counts.forEach((rule, c) -> {
            double rate = c[0] == 0 ? 0 : (double) c[1] / c[0];
            out.add(new RuleQuality(rule, tools.get(rule), c[0], c[1], c[2], rate, c[0] >= MIN_SAMPLE && rate >= REVIEW_RATE));
        });
        out.sort(Comparator.comparing(RuleQuality::needsReview).reversed()
                .thenComparing(Comparator.comparingDouble(RuleQuality::falsePositiveRate).reversed())
                .thenComparing(Comparator.comparingLong(RuleQuality::total).reversed())
                .thenComparing(RuleQuality::ruleId));
        return out;
    }

    private static boolean isCounted(Finding f) {
        return f.getCategory() != Category.DEPENDENCY && f.getRuleId() != null && !f.getRuleId().isBlank();
    }

    private static void tally(Finding f, Snapshot snap, Map<String, long[]> counts, Map<String, String> tools) {
        String rule = normalize(f);
        long[] c = counts.computeIfAbsent(rule, k -> new long[COUNTERS_PER_RULE]);
        tools.putIfAbsent(rule, f.getToolSource());
        c[0]++;
        SuppressionReason reason = f.getFingerprint() == null ? null : snap.reasonByFingerprint().get(f.getFingerprint());
        if (reason == SuppressionReason.FALSE_POSITIVE) {
            c[1]++;
        } else if (reason == SuppressionReason.ACCEPTED_RISK) {
            c[2]++;
        }
    }

    /** O Opengrep (e o Semgrep) prefixa o id com o caminho do arquivo de regras, que muda entre ambientes: fica só o nome da regra. */
    public static String normalize(Finding f) {
        String id = f.getRuleId();
        if (com.sentinel.audit.analyzer.SastEngine.isSastTool(f.getToolSource())) {
            int dot = id.lastIndexOf('.');
            if (dot >= 0 && dot < id.length() - 1) {
                return id.substring(dot + 1);
            }
        }
        return id;
    }
}
