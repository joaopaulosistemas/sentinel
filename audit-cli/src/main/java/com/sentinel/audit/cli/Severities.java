package com.sentinel.audit.cli;

import com.fasterxml.jackson.databind.JsonNode;

/** Ordem das severidades e contagem dos achados que valem para o pipeline. */
final class Severities {

    static final int RANK_CRITICAL = 5;
    static final int RANK_HIGH = 4;
    private static final int RANK_MEDIUM = 3;
    static final int RANK_LOW = 2;
    private static final int RANK_INFO = 1;

    private Severities() { }

    /** Quantos findings têm severidade igual ou maior que {@code minimum}. */
    static long countAtLeast(JsonNode findings, String minimum) {
        int min = rank(minimum);
        long count = 0;
        if (findings != null) {
            for (JsonNode f : findings) {
                if (counts(f) && rank(f.path("severity").asText("")) >= min) {
                    count++;
                }
            }
        }
        return count;
    }

    /** Modo sombra e suprimidos não derrubam o pipeline (também não pesam no score). */
    static boolean counts(JsonNode finding) {
        return !finding.path("shadow").asBoolean(false) && !"SUPPRESSED".equals(finding.path("status").asText(""));
    }

    static int rank(String severity) {
        return switch (severity) {
            case "CRITICAL" -> RANK_CRITICAL;
            case "HIGH" -> RANK_HIGH;
            case "MEDIUM" -> RANK_MEDIUM;
            case "LOW" -> RANK_LOW;
            case "INFO" -> RANK_INFO;
            default -> 0;
        };
    }
}
