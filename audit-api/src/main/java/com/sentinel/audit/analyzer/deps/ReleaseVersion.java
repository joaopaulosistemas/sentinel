package com.sentinel.audit.analyzer.deps;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Versão comparável para situar a dependência nas faixas do OSV: números de release e, em seguida, o
 * estágio de pré-versão (dev, alpha, beta, milestone, rc, snapshot), que vem antes da versão final.
 * Qualificador desconhecido ({@code jre}, {@code android}, {@code sp}) conta como versão final.
 * É uma aproximação: não reproduz toda a ordem do Maven, do SemVer nem da PEP 440.
 *
 * @param numbers     componentes numéricos iniciais, sem os zeros finais
 * @param stage       posição do estágio; a versão final vem depois de todas as pré-versões
 * @param stageNumber número do estágio ({@code rc2} → 2), zero quando não há
 */
record ReleaseVersion(List<BigInteger> numbers, int stage, BigInteger stageNumber)
        implements Comparable<ReleaseVersion> {

    private static final Pattern TOKEN = Pattern.compile("\\d+|[a-z]+");
    private static final int FINAL_STAGE = 6;
    private static final Map<String, Integer> PRE_RELEASE_STAGES = Map.ofEntries(
            Map.entry("dev", 0), Map.entry("alpha", 1), Map.entry("a", 1), Map.entry("beta", 2),
            Map.entry("b", 2), Map.entry("milestone", 3), Map.entry("m", 3), Map.entry("rc", 4),
            Map.entry("cr", 4), Map.entry("pre", 4), Map.entry("preview", 4), Map.entry("snapshot", 5));

    ReleaseVersion {
        numbers = List.copyOf(numbers);
    }

    /** Vazio quando o texto não começa por número ({@code latest}, {@code ${x}}). */
    static Optional<ReleaseVersion> parse(String text) {
        Matcher m = TOKEN.matcher(text.strip().toLowerCase(Locale.ROOT).replaceFirst("^v(?=\\d)", ""));
        List<String> tokens = new ArrayList<>();
        while (m.find()) {
            tokens.add(m.group());
        }
        List<BigInteger> numbers = new ArrayList<>();
        int i = 0;
        while (i < tokens.size() && isNumber(tokens.get(i))) {
            numbers.add(new BigInteger(tokens.get(i++)));
        }
        if (numbers.isEmpty()) {
            return Optional.empty();
        }
        while (!numbers.isEmpty() && numbers.get(numbers.size() - 1).signum() == 0) {
            numbers.remove(numbers.size() - 1);
        }
        int stage = i < tokens.size() ? PRE_RELEASE_STAGES.getOrDefault(tokens.get(i), FINAL_STAGE) : FINAL_STAGE;
        boolean numbered = stage != FINAL_STAGE && i + 1 < tokens.size() && isNumber(tokens.get(i + 1));
        BigInteger stageNumber = numbered ? new BigInteger(tokens.get(i + 1)) : BigInteger.ZERO;
        return Optional.of(new ReleaseVersion(numbers, stage, stageNumber));
    }

    private static boolean isNumber(String token) {
        return Character.isDigit(token.charAt(0));
    }

    @Override
    public int compareTo(ReleaseVersion other) {
        for (int i = 0; i < Math.max(numbers.size(), other.numbers.size()); i++) {
            int byNumber = numberAt(i).compareTo(other.numberAt(i));
            if (byNumber != 0) {
                return byNumber;
            }
        }
        int byStage = Integer.compare(stage, other.stage);
        return byStage != 0 ? byStage : stageNumber.compareTo(other.stageNumber);
    }

    private BigInteger numberAt(int index) {
        return index < numbers.size() ? numbers.get(index) : BigInteger.ZERO;
    }
}
