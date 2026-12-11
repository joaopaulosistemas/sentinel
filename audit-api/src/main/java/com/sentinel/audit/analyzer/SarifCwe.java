package com.sentinel.audit.analyzer;

import tools.jackson.databind.JsonNode;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Lê o CWE de um resultado SARIF (SARIF 2.1.0, seção 3.19), onde cada ferramenta o coloca. */
final class SarifCwe {
    private static final Pattern CWE_NUMBER = Pattern.compile("(?<![a-z0-9])cwe[-_ ]?(\\d{1,7})(?!\\d)", Pattern.CASE_INSENSITIVE);
    private static final Pattern DIGITS_ONLY = Pattern.compile("\\d{1,7}");

    private SarifCwe() { }

    /**
     * CWE do achado, no formato {@code CWE-NN} sem zeros à esquerda, ou {@code null} se a ferramenta não disse.
     * Ordem: {@code result.taxa} (o mais específico), {@code rule.relationships[].target} e {@code rule.properties.tags}
     * (SARIF 2.1.0, seção 3.19; tags são a convenção de CodeQL, Joern e Semgrep). A primeira que trouxer um CWE vale.
     * Não reaproveita {@code SemgrepMapper.extractCwe}: aquele lê um só campo do Semgrep e não normaliza zeros.
     */
    static String of(JsonNode result, JsonNode rule) {
        String cwe = fromReferences(result.path("taxa"));
        if (cwe == null && rule != null) {
            for (JsonNode rel : rule.path("relationships")) {
                cwe = fromReference(rel.path("target"));
                if (cwe != null) {
                    break;
                }
            }
        }
        if (cwe == null && rule != null) {
            for (JsonNode tag : rule.path("properties").path("tags")) {
                cwe = fromText(tag.asString(""));
                if (cwe != null) {
                    break;
                }
            }
        }
        return cwe;
    }

    private static String fromReferences(JsonNode refs) {
        for (JsonNode ref : refs) {
            String cwe = fromReference(ref);
            if (cwe != null) {
                return cwe;
            }
        }
        return null;
    }

    /** {@code reportingDescriptorReference}: id "CWE-89" ou "89" (este só se o componente for a taxonomia CWE). */
    private static String fromReference(JsonNode ref) {
        String id = ref.path("id").asString("").trim();
        String component = ref.path("toolComponent").path("name").asString("").trim();
        if (DIGITS_ONLY.matcher(id).matches() && component.toUpperCase(Locale.ROOT).startsWith("CWE")) {
            return normalize(id);
        }
        return fromText(id);
    }

    private static String fromText(String text) {
        Matcher m = CWE_NUMBER.matcher(text);
        return m.find() ? normalize(m.group(1)) : null;
    }

    /** Tira zeros à esquerda; CWE-0 não existe e vira ausência. */
    private static String normalize(String digits) {
        String n = digits.replaceFirst("^0+", "");
        return n.isEmpty() ? null : "CWE-" + n;
    }
}
