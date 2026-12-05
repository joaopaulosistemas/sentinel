package com.sentinel.audit.service;

import com.sentinel.audit.dto.AuditDiffResponse;
import com.sentinel.audit.dto.FindingMapper;
import com.sentinel.audit.dto.FindingResponse;
import com.sentinel.audit.dto.SuppressRequest;
import com.sentinel.audit.dto.TrendPoint;
import com.sentinel.audit.model.AuditRun;
import com.sentinel.audit.model.AuditedSystem;
import com.sentinel.audit.model.Finding;
import com.sentinel.audit.model.FindingStatus;
import com.sentinel.audit.model.FindingSuppression;
import com.sentinel.audit.model.Severity;
import com.sentinel.audit.repository.AuditRunRepository;
import com.sentinel.audit.repository.FindingRepository;
import com.sentinel.audit.repository.FindingSuppressionRepository;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Ciclo de vida dos findings entre auditorias: o que é novo, o que foi corrigido, o que foi
 * suprimido (falso positivo / risco aceito) e como o score evolui no tempo.
 */
@ApplicationScoped
public class FindingLifecycleService {

    /**
     * Base de comparação de uma auditoria.
     *
     * @param baseAuditId           auditoria anterior (mesmo sistema e branch), ou {@code null} se for a primeira
     * @param previousFingerprints  fingerprints da auditoria anterior
     * @param suppressedFingerprints fingerprints com supressão ainda válida para o sistema
     */
    public record Baseline(Long baseAuditId, Set<String> previousFingerprints, Set<String> suppressedFingerprints) {
        public static Baseline empty() {
            return new Baseline(null, Set.of(), Set.of());
        }
    }

    @Inject
    AuditRunRepository auditRunRepository;

    @Inject
    FindingRepository findingRepository;

    @Inject
    FindingSuppressionRepository suppressionRepository;

    @Inject
    ScoringService scoringService;

    // ------------------------------------------------------------------ durante a auditoria

    /** Lê (dentro de uma transação) o que a auditoria precisa para marcar novos e suprimidos. */
    @Transactional
    public Baseline loadBaseline(Long auditRunId) {
        AuditRun run = auditRunRepository.findById(auditRunId);
        if (run == null) {
            return Baseline.empty();
        }
        Long systemId = run.getSystem().getId();
        Set<String> suppressed = new HashSet<>();
        for (FindingSuppression s : suppressionRepository.findActiveBySystemId(systemId, LocalDateTime.now())) {
            suppressed.add(s.getFingerprint());
        }
        AuditRun previous = previousFor(run, auditRunId);
        if (previous == null) {
            return new Baseline(null, Set.of(), suppressed);
        }
        return new Baseline(previous.getId(), NewCodeGate.fingerprints(findingRepository.findByAuditRunId(previous.getId())), suppressed);
    }

    /**
     * Base de comparação: a auditoria completa anterior do mesmo branch; para auditoria de PR, a última completa do
     * branch base (ou, se o branch base nunca foi auditado com esse nome, a do branch padrão).
     */
    AuditRun previousFor(AuditRun run, Long auditId) {
        Long systemId = run.getSystem().getId();
        if (run.getBaseRef() == null || run.getBaseRef().isBlank()) {
            return auditRunRepository.findPreviousCompleted(systemId, run.getBranch(), auditId);
        }
        AuditRun base = auditRunRepository.findPreviousCompleted(systemId, run.getBaseRef(), auditId);
        return base != null ? base : auditRunRepository.findPreviousCompleted(systemId, null, auditId);
    }

    /** Calcula o fingerprint, marca os novos e suprime os que têm supressão válida. */
    public static void apply(List<Finding> findings, Baseline baseline) {
        Map<String, Integer> occurrences = new HashMap<>();
        for (Finding f : findings) {
            String base = Fingerprints.compute(f);
            int ordinal = occurrences.merge(base, 1, Integer::sum) - 1;
            f.setFingerprint(Fingerprints.withOrdinal(base, ordinal));
            f.setIsNew(baseline.baseAuditId() == null ? null : !NewCodeGate.existedBefore(f, baseline.previousFingerprints()));
            if (baseline.suppressedFingerprints().contains(f.getFingerprint())) {
                f.setStatus(FindingStatus.SUPPRESSED);
            }
        }
    }

    /** Findings que contam para o score (tudo menos os suprimidos). */
    public static List<Finding> active(List<Finding> findings) {
        return findings.stream().filter(NewCodeGate::isActive).toList();
    }

    // ------------------------------------------------------------------ supressão

    @Transactional
    public FindingSuppression suppress(Long findingId, SuppressRequest request) {
        Finding finding = findingRepository.findById(findingId);
        if (finding == null) {
            throw new ResourceNotFoundException("Finding não encontrado: " + findingId);
        }
        AuditRun run = finding.getAuditRun();
        AuditedSystem system = run.getSystem();
        String fingerprint = fingerprintOf(finding);
        if (request.expiresAt() != null && !request.expiresAt().isAfter(LocalDateTime.now())) {
            throw new InvalidInputException("A data de validade da supressão deve estar no futuro");
        }

        FindingSuppression s = suppressionRepository.findBySystemAndFingerprint(system.getId(), fingerprint)
                .orElseGet(FindingSuppression::new);
        s.setSystem(system);
        s.setFingerprint(fingerprint);
        s.setReason(request.reason());
        s.setJustification(request.justification().strip());
        s.setCreatedBy(request.createdBy());
        s.setCreatedAt(LocalDateTime.now());
        s.setExpiresAt(request.expiresAt());
        s.setRuleId(finding.getRuleId());
        s.setFilePath(finding.getFilePath());
        s.setTitle(finding.getTitle());
        if (s.getId() == null) {
            suppressionRepository.persist(s);
        }

        // Efeito imediato na auditoria do finding e na mais recente do sistema.
        for (AuditRun target : runsToUpdate(run, system.getId())) {
            setStatusByFingerprint(target, fingerprint, FindingStatus.SUPPRESSED);
            rescore(target);
        }
        return s;
    }

    @Transactional
    public void removeSuppression(Long systemId, Long suppressionId) {
        FindingSuppression s = suppressionRepository.findById(suppressionId);
        if (s == null || !s.getSystem().getId().equals(systemId)) {
            throw new ResourceNotFoundException("Supressão não encontrada: " + suppressionId);
        }
        String fingerprint = s.getFingerprint();
        suppressionRepository.delete(s);
        List<AuditRun> latest = auditRunRepository.findLatestCompleted(systemId, 1);
        for (AuditRun target : latest) {
            setStatusByFingerprint(target, fingerprint, FindingStatus.OPEN);
            rescore(target);
        }
    }

    @Transactional
    public List<FindingSuppression> listSuppressions(Long systemId) {
        return suppressionRepository.findBySystemId(systemId);
    }

    private List<AuditRun> runsToUpdate(AuditRun own, Long systemId) {
        List<AuditRun> runs = new ArrayList<>();
        runs.add(own);
        for (AuditRun latest : auditRunRepository.findLatestCompleted(systemId, 1)) {
            if (!latest.getId().equals(own.getId())) {
                runs.add(latest);
            }
        }
        return runs;
    }

    private void setStatusByFingerprint(AuditRun run, String fingerprint, FindingStatus status) {
        for (Finding f : findingRepository.findByAuditRunId(run.getId())) {
            if (fingerprint.equals(fingerprintOf(f))) {
                if (status == FindingStatus.OPEN && f.getStatus() != FindingStatus.SUPPRESSED) {
                    continue; // não reabre o que foi marcado FIXED/ACKNOWLEDGED por outro caminho
                }
                f.setStatus(status);
            }
        }
    }

    /** Recalcula o score da auditoria sem os findings suprimidos. */
    void rescore(AuditRun run) {
        if (run.getRiskScore() == null) {
            return;
        }
        run.setRiskScore(scoringService.calculate(active(findingRepository.findByAuditRunId(run.getId())), run.getLinesOfCode()));
    }

    // ------------------------------------------------------------------ comparação e tendência

    @Transactional
    public AuditDiffResponse diff(Long auditId) {
        AuditRun run = auditRunRepository.findById(auditId);
        if (run == null) {
            throw new ResourceNotFoundException("Auditoria não encontrada: " + auditId);
        }
        Double overall = overallOf(run);
        AuditRun base = previousFor(run, auditId);
        if (base == null) {
            return new AuditDiffResponse(auditId, null, false, overall, null, null, List.of(), List.of(), 0);
        }
        List<Finding> current = active(findingRepository.findByAuditRunId(auditId));
        List<Finding> baseFindings = findingRepository.findByAuditRunId(base.getId());
        List<Finding> previous = active(baseFindings);

        // Novo = ausente de toda a base (mesmo critério do isNew e do gate); suprimido ou rascunho lá continua legado.
        List<FindingResponse> added = NewCodeGate.separate(current, NewCodeGate.fingerprints(baseFindings))
                .newFindings().stream().map(FindingMapper::toResponse).toList();
        List<FindingResponse> resolved = responsesNotIn(previous, NewCodeGate.fingerprints(current));
        int persisting = current.size() - added.size();
        Double baseOverall = overallOf(base);
        Double delta = overall == null || baseOverall == null ? null : Math.round((overall - baseOverall) * 100.0) / 100.0;
        return new AuditDiffResponse(auditId, base.getId(), true, overall, baseOverall, delta, added, resolved, persisting);
    }

    /**
     * Quality gate por código novo: reprova só pelos achados ativos que apareceram desde a auditoria base (a mesma da
     * comparação) com severidade igual ou acima de {@code threshold}; os legados nunca reprovam.
     *
     * @param threshold severidade mínima que reprova; {@code null} usa {@link NewCodeGate#DEFAULT_THRESHOLD}
     */
    @Transactional
    public NewCodeGate.Verdict newCodeGate(Long auditId, Severity threshold) {
        AuditRun run = auditRunRepository.findById(auditId);
        if (run == null) {
            throw new ResourceNotFoundException("Auditoria não encontrada: " + auditId);
        }
        AuditRun base = previousFor(run, auditId);
        Set<String> baseFingerprints = base == null ? null : NewCodeGate.fingerprints(findingRepository.findByAuditRunId(base.getId()));
        return NewCodeGate.evaluate(findingRepository.findByAuditRunId(auditId), baseFingerprints, threshold);
    }

    private static Double overallOf(AuditRun run) {
        return run.getRiskScore() == null ? null : run.getRiskScore().getOverall();
    }

    /** Os achados de {@code findings} cuja impressão digital não está em {@code fingerprints}, já como resposta. */
    private static List<FindingResponse> responsesNotIn(List<Finding> findings, Set<String> fingerprints) {
        List<FindingResponse> out = new ArrayList<>();
        for (Finding f : findings) {
            if (!fingerprints.contains(fingerprintOf(f))) {
                out.add(FindingMapper.toResponse(f));
            }
        }
        return out;
    }

    @Transactional
    public List<TrendPoint> trend(Long systemId, int limit) {
        List<AuditRun> runs = new ArrayList<>(auditRunRepository.findLatestCompleted(systemId, Math.max(1, Math.min(limit, 100))));
        Collections.reverse(runs);
        List<TrendPoint> points = new ArrayList<>();
        // Uma consulta para as contagens de todas as auditorias do gráfico (antes era uma por auditoria).
        var counts = findingRepository.countBySeverityForRuns(runs.stream().filter(r -> r.getRiskScore() != null).map(AuditRun::getId).toList());
        for (AuditRun r : runs) {
            if (r.getRiskScore() == null) {
                continue;
            }
            points.add(new TrendPoint(r.getId(), r.getBranch(), r.getCompletedAt(),
                    r.getRiskScore().getOverall(), r.getRiskScore().getSecurity(), r.getRiskScore().getQuality(),
                    r.getRiskScore().getArchitecture(), r.getRiskScore().getDependencies(),
                    r.getRiskScore().getObservability(), r.getRiskScore().getPerformance(),
                    counts.get(r.getId())));
        }
        return points;
    }

    // ------------------------------------------------------------------ util

    /** Fingerprint gravado, ou calculado na hora para auditorias antigas (anteriores a este recurso). */
    private static String fingerprintOf(Finding f) {
        return NewCodeGate.fingerprintOf(f);
    }
}
