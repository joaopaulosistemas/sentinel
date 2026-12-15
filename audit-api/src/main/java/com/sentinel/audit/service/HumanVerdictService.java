package com.sentinel.audit.service;

import com.sentinel.audit.dto.HumanVerdictRequest;
import com.sentinel.audit.model.HumanVerdict;
import com.sentinel.audit.model.VerdictKind;
import com.sentinel.audit.repository.HumanVerdictRepository;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Vereditos humanos sobre achados conferidos por amostragem. Mede, por regra, quantos conferidos eram falso positivo de fato,
 * o número que o time não consegue ver só pelas supressões (que dizem o que o time marcou, não o que alguém conferiu).
 */
@ApplicationScoped
public class HumanVerdictService {

    /** Resumo por regra. {@code falsePositiveRate} é falso positivo sobre (procede + não procede); dúvida não entra. */
    public record RuleVerdictSummary(
            @Schema(description = "Regra conferida.") String ruleId,
            @Schema(description = "Vereditos dados, contando as dúvidas.") long total,
            @Schema(description = "Quantos conferidos procedem.") long truePositive,
            @Schema(description = "Quantos conferidos não procedem (a regra errou).") long falsePositive,
            @Schema(description = "Quantas dúvidas.") long unsure,
            @Schema(description = "Proporção de falsos positivos entre os que a pessoa decidiu (0 a 1); 0 se ninguém decidiu ainda.") double falsePositiveRate) {}

    @Inject
    HumanVerdictRepository repository;

    /** Grava o veredito; quem repete (regra, arquivo, linha, revisor) atualiza o próprio. */
    @Transactional
    public HumanVerdict save(HumanVerdictRequest request) {
        String reviewer = request.reviewer().trim();
        if (reviewer.isEmpty()) {
            throw new InvalidInputException("Informe quem conferiu o achado.");
        }
        // Mesma normalização de remove e list: sem isso, "r1 " gravado não é achado por remove("r1", ...).
        String ruleId = request.ruleId().trim();
        String filePath = request.filePath().trim();
        HumanVerdict v = repository.findItem(ruleId, filePath, request.lineNumber(), reviewer)
                .orElseGet(HumanVerdict::new);
        v.setRuleId(ruleId);
        v.setFilePath(filePath);
        v.setLineNumber(request.lineNumber());
        v.setReviewer(reviewer);
        v.setVerdict(request.verdict());
        String note = request.note() == null ? "" : request.note().trim();
        v.setNote(note.isEmpty() ? null : note);
        v.setDecidedAt(LocalDateTime.now());
        if (v.getId() == null) {
            repository.persist(v);
        }
        return v;
    }

    /**
     * Apaga o veredito que esta pessoa deu a este achado. Idempotente: se não houver veredito, não faz nada.
     * Só mexe na linha do próprio revisor; o veredito de outra pessoa no mesmo achado fica.
     */
    @Transactional
    public void remove(String ruleId, String filePath, int lineNumber, String reviewer) {
        if (isBlank(ruleId) || isBlank(filePath) || isBlank(reviewer) || lineNumber < 1) {
            throw new InvalidInputException("Informe regra, arquivo, linha (a partir de 1) e quem conferiu.");
        }
        repository.findItem(ruleId.trim(), filePath.trim(), lineNumber, reviewer.trim()).ifPresent(v -> repository.delete(v));
    }

    /** Vereditos, os mais recentes primeiro; com {@code ruleId} só os daquela regra. */
    public List<HumanVerdict> list(String ruleId) {
        return ruleId == null || ruleId.isBlank() ? repository.findAllRecentFirst() : repository.findByRuleRecentFirst(ruleId.trim());
    }

    public List<RuleVerdictSummary> summary() {
        return summarize(repository.findAllRecentFirst());
    }

    private static boolean isBlank(String text) {
        return text == null || text.isBlank();
    }

    /** Contagem dos vereditos de uma regra; dúvida não entra na taxa. */
    private static final class Tally {
        long truePositive;
        long falsePositive;
        long unsure;

        void add(VerdictKind kind) {
            switch (kind) {
                case TRUE_POSITIVE -> truePositive++;
                case FALSE_POSITIVE -> falsePositive++;
                default -> unsure++;
            }
        }

        RuleVerdictSummary toSummary(String ruleId) {
            long decided = truePositive + falsePositive;
            double rate = decided == 0 ? 0.0 : (double) falsePositive / decided;
            return new RuleVerdictSummary(ruleId, decided + unsure, truePositive, falsePositive, unsure, rate);
        }
    }

    /** Conta por regra; as com maior taxa de falso positivo primeiro (desempate: mais conferidas, depois pelo nome). */
    static List<RuleVerdictSummary> summarize(List<HumanVerdict> verdicts) {
        Map<String, Tally> byRule = new TreeMap<>();
        for (HumanVerdict v : verdicts) {
            byRule.computeIfAbsent(v.getRuleId(), rule -> new Tally()).add(v.getVerdict());
        }
        return byRule.entrySet().stream()
                .map(entry -> entry.getValue().toSummary(entry.getKey()))
                .sorted(Comparator.comparingDouble(RuleVerdictSummary::falsePositiveRate).reversed()
                        .thenComparing(Comparator.comparingLong(RuleVerdictSummary::total).reversed())
                        .thenComparing(RuleVerdictSummary::ruleId))
                .toList();
    }
}
