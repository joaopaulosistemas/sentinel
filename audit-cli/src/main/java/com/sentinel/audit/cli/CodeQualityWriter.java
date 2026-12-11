package com.sentinel.audit.cli;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Map;

/**
 * Converte os findings no JSON do GitLab Code Quality (artifacts:reports:codequality): um array de objetos com
 * {@code description}, {@code check_name}, {@code fingerprint}, {@code severity} e {@code location}.
 * O GitLab usa o {@code fingerprint} para dizer o que é novo ou resolvido no merge request, por isso ele
 * precisa ser estável entre execuções e único dentro do relatório.
 *
 * <p>Achados em modo sombra e suprimidos ficam de fora, como no gate do CLI ({@link AuditCli#counts}).
 */
final class CodeQualityWriter {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    /** O GitLab exige um caminho; achado sem arquivo (ex.: de arquitetura) aponta para a raiz do repositório. */
    private static final String ROOT_PATH = ".";

    private CodeQualityWriter() {}

    static String write(JsonNode findings) throws Exception {
        ArrayNode report = MAPPER.createArrayNode();
        Map<String, Integer> seen = new HashMap<>();
        if (findings != null) {
            for (JsonNode f : findings) {
                if (Severities.counts(f)) {
                    report.add(issueOf(f, seen));
                }
            }
        }
        return MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(report);
    }

    private static ObjectNode issueOf(JsonNode f, Map<String, Integer> seen) {
        String ruleId = text(f, "ruleId", "sentinel-audit-" + text(f, "category", "finding").toLowerCase(Locale.ROOT));
        String title = text(f, "title", ruleId);
        String description = text(f, "description", "");
        String path = SarifWriter.normalizePath(text(f, "filePath", ""));
        if (path.isEmpty()) {
            path = ROOT_PATH;
        }
        int line = Math.max(f.path("lineNumber").asInt(0), 1);

        ObjectNode issue = MAPPER.createObjectNode();
        issue.put("description", description.isBlank() ? title : title + " — " + description);
        issue.put("check_name", ruleId);
        issue.put("fingerprint", fingerprint(f, new Place(ruleId, path, title, line), seen));
        issue.put("severity", severity(text(f, "severity", "MEDIUM")));
        ObjectNode location = issue.putObject("location");
        location.put("path", path);
        location.putObject("lines").put("begin", line);
        return issue;
    }

    /** CRITICAL e HIGH bloqueiam no GitLab; INFO e LOW só informam. Severidade desconhecida vira {@code major}. */
    static String severity(String sentinelSeverity) {
        return switch (sentinelSeverity.toUpperCase(Locale.ROOT)) {
            case "CRITICAL" -> "blocker";
            case "HIGH" -> "critical";
            case "MEDIUM" -> "major";
            case "LOW" -> "minor";
            case "INFO" -> "info";
            default -> "major";
        };
    }

    /** Onde e o que o achado é, para montar a impressão digital: regra, arquivo, título e linha (a partir de 1). */
    record Place(String ruleId, String path, String title, int line) { }

    /**
     * SHA-256 de regra + arquivo + identidade do achado. Com a impressão digital do servidor, a linha não entra
     * (o achado não vira "novo" só porque o código acima dele andou); sem ela, usa título e linha.
     * Achados idênticos no relatório ganham sufixo de ocorrência, para o GitLab não descartar nenhum;
     * como são idênticos, a ordem em que chegam não muda o conjunto de fingerprints.
     */
    static String fingerprint(JsonNode f, Place place, Map<String, Integer> seen) {
        String server = text(f, "fingerprint", "");
        String identity = server.isEmpty() ? place.title() + "\u0000" + place.line() : "fp\u0000" + server;
        String base = place.ruleId() + "\u0000" + place.path() + "\u0000" + identity;
        int occurrence = seen.merge(base, 1, Integer::sum);
        return sha256(occurrence == 1 ? base : base + "\u0000#" + occurrence);
    }

    private static String sha256(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 indisponível nesta JVM", e);
        }
    }

    private static String text(JsonNode node, String field, String fallback) {
        JsonNode v = node.path(field);
        return v.isMissingNode() || v.isNull() || v.asText().isBlank() ? fallback : v.asText();
    }
}
