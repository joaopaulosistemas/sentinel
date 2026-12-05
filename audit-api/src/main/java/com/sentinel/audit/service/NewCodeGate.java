package com.sentinel.audit.service;

import com.sentinel.audit.model.Category;
import com.sentinel.audit.model.Finding;
import com.sentinel.audit.model.FindingStatus;
import com.sentinel.audit.model.Severity;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Quality gate por código novo: separa, entre duas execuções, os achados <b>novos</b> dos <b>legados</b> e reprova só
 * pelos novos.
 * <p>
 * Novo é o achado cuja identidade ({@link Fingerprints}: regra + arquivo + trecho, sem a linha) não aparece em nenhum
 * achado da execução base, qualquer que fosse o estado dele lá. Um achado que estava suprimido na base (e cuja
 * supressão venceu) ou que vinha de regra em rascunho continua sendo legado: o código não mudou. Dependências gravadas
 * no formato antigo de identidade também são reconhecidas. É o mesmo critério do {@code isNew} gravado na auditoria
 * ({@link FindingLifecycleService#apply}) e da lista {@code newFindings} da comparação, para que a tela, o relatório
 * e o gate digam a mesma coisa.
 * <p>
 * Entram no gate só os achados ativos (os que pesam na nota): suprimidos e de regra em rascunho ficam de fora.
 */
public final class NewCodeGate {

    /** Severidade mínima que reprova quando nenhuma é informada (a mesma do aviso de achados novos). */
    public static final Severity DEFAULT_THRESHOLD = Severity.HIGH;

    /** Resultado do gate. {@code SEM_BASE}: primeira execução, não há com o que comparar, então não reprova. */
    public enum Result { APROVADO, REPROVADO, SEM_BASE }

    /** Achados ativos de uma execução, divididos em novos e legados, na ordem em que vieram. */
    public record Separation(List<Finding> newFindings, List<Finding> legacyFindings) {}

    /**
     * Decisão do gate.
     *
     * @param threshold   severidade mínima que reprova
     * @param blocking    achados novos com severidade igual ou acima do limite (os que reprovam)
     * @param newCount    quantos achados ativos são novos
     * @param legacyCount quantos achados ativos já existiam na base (nunca reprovam)
     */
    public record Verdict(Result result, Severity threshold, List<Finding> blocking, int newCount, int legacyCount) {
        public boolean passed() {
            return result != Result.REPROVADO;
        }
    }

    private NewCodeGate() {}

    /**
     * Decide o gate de uma execução.
     *
     * @param findings         achados da execução avaliada
     * @param baseFingerprints identidades de todos os achados da execução base; {@code null} quando não há base
     * @param threshold        severidade mínima que reprova; {@code null} usa {@link #DEFAULT_THRESHOLD}
     */
    public static Verdict evaluate(List<Finding> findings, Set<String> baseFingerprints, Severity threshold) {
        Severity limit = threshold == null ? DEFAULT_THRESHOLD : threshold;
        if (baseFingerprints == null) {
            return new Verdict(Result.SEM_BASE, limit, List.of(), 0, 0);
        }
        Separation s = separate(findings, baseFingerprints);
        List<Finding> blocking = s.newFindings().stream().filter(f -> atLeast(f.getSeverity(), limit)).toList();
        return new Verdict(blocking.isEmpty() ? Result.APROVADO : Result.REPROVADO, limit, blocking,
                s.newFindings().size(), s.legacyFindings().size());
    }

    /** Divide os achados ativos de {@code findings} em novos e legados em relação às identidades da base. */
    public static Separation separate(List<Finding> findings, Set<String> baseFingerprints) {
        List<Finding> added = new ArrayList<>();
        List<Finding> legacy = new ArrayList<>();
        for (Finding f : findings) {
            if (!isActive(f)) {
                continue;
            }
            (existedBefore(f, baseFingerprints) ? legacy : added).add(f);
        }
        return new Separation(List.copyOf(added), List.copyOf(legacy));
    }

    /** Já estava na base? Dependências também são reconhecidas pela identidade do formato antigo. */
    public static boolean existedBefore(Finding f, Set<String> baseFingerprints) {
        return baseFingerprints.contains(fingerprintOf(f))
                || (f.getCategory() == Category.DEPENDENCY
                        && baseFingerprints.contains(Fingerprints.legacyDependency(f)));
    }

    /** Identidades de uma execução, de todos os achados (inclusive suprimidos e de regra em rascunho). */
    public static Set<String> fingerprints(Collection<Finding> findings) {
        Set<String> set = new HashSet<>();
        for (Finding f : findings) {
            set.add(fingerprintOf(f));
        }
        return set;
    }

    /** Fingerprint gravado, ou calculado na hora para auditorias antigas (anteriores ao fingerprint). */
    static String fingerprintOf(Finding f) {
        return f.getFingerprint() != null ? f.getFingerprint() : Fingerprints.compute(f);
    }

    /** Pesa na nota: não está suprimido nem vem de regra em rascunho. */
    static boolean isActive(Finding f) {
        return f.getStatus() != FindingStatus.SUPPRESSED && !Boolean.TRUE.equals(f.getShadow());
    }

    /** Severidade ausente não reprova; no enum, a mais grave vem primeiro. */
    private static boolean atLeast(Severity severity, Severity limit) {
        return severity != null && severity.ordinal() <= limit.ordinal();
    }
}
