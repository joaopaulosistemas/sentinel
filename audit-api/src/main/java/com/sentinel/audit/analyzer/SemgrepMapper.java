package com.sentinel.audit.analyzer;

import tools.jackson.databind.JsonNode;
import com.sentinel.audit.model.AuditRun;
import com.sentinel.audit.model.Category;
import com.sentinel.audit.model.Finding;
import com.sentinel.audit.model.Severity;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Converte um resultado do JSON do Semgrep em {@link Finding}: gravidade, categoria, CWE, modo sombra e caminho relativo. */
final class SemgrepMapper {

    private static final String TOOL = SastEngine.TOOL_NAME;
    private static final String ELLIPSIS = "...";
    private static final int TITLE_MAX_CHARS = 500;
    /** Tamanho das colunas {@code description} e {@code code_snippet} de Finding. */
    static final int TEXT_MAX_CHARS = 2000;
    private static final Pattern CWE_PATTERN = Pattern.compile("CWE-\\d+", Pattern.CASE_INSENSITIVE);

    private SemgrepMapper() {
    }

    /** Corta o texto em {@value #TEXT_MAX_CHARS} caracteres (com reticências), para não estourar a coluna no persist do lote. */
    static String limitar(String texto) {
        if (texto == null || texto.length() <= TEXT_MAX_CHARS) {
            return texto;
        }
        return texto.substring(0, TEXT_MAX_CHARS - ELLIPSIS.length()) + ELLIPSIS;
    }

    static Finding toFinding(JsonNode result, Path projectPath, AuditRun auditRun) {
        Finding finding = new Finding();
        finding.setAuditRun(auditRun);
        finding.setToolSource(TOOL);

        String checkId = result.path("check_id").asString("");
        finding.setRuleId(checkId);
        finding.setFilePath(relativize(projectPath, result.path("path").asString("")));
        finding.setLineNumber(result.path("start").path("line").asInt(0));

        JsonNode extra = result.path("extra");
        String message = extra.path("message").asString(checkId);
        finding.setTitle(message.length() > TITLE_MAX_CHARS ? message.substring(0, TITLE_MAX_CHARS - ELLIPSIS.length()) + ELLIPSIS : message);
        finding.setDescription(limitar(message));

        // Sem login, o Semgrep devolve "requires login" no lugar do trecho de código.
        String codeSnippet = extra.path("lines").asString("");
        if (!codeSnippet.isBlank() && !"requires login".equalsIgnoreCase(codeSnippet.strip())) {
            finding.setCodeSnippet(limitar(codeSnippet));
        }

        JsonNode metadata = extra.path("metadata");
        finding.setCveId(extractCwe(metadata.path("cwe")));
        finding.setSeverity(mapSeverity(extra.path("severity").asString("WARNING")));
        finding.setCategory(mapCategory(checkId, metadata.path("category").asString("")));
        if (isShadowStatus(metadata.path("status").asString(""))) {
            finding.setShadow(true);                  // regra em rascunho/experimental: aparece, mas não pesa no score
        }

        return finding;
    }

    /** Regras {@code draft} e {@code experimental} começam em modo sombra até serem promovidas (status: stable). */
    static boolean isShadowStatus(String status) {
        return "draft".equalsIgnoreCase(status) || "experimental".equalsIgnoreCase(status);
    }

    /** O campo {@code cwe} pode ser texto ("CWE-89: ...") ou lista; devolve só o "CWE-NN". */
    static String extractCwe(JsonNode cwe) {
        String raw = "";
        if (cwe.isArray() && !cwe.isEmpty()) {
            raw = cwe.get(0).asString("");
        } else if (cwe.isString()) {
            raw = cwe.asString("");
        }
        Matcher m = CWE_PATTERN.matcher(raw);
        return m.find() ? m.group().toUpperCase(Locale.ROOT) : null;
    }

    private static String relativize(Path root, String path) {
        if (path.isBlank()) {
            return path;
        }
        try {
            Path p = Paths.get(path);
            return p.isAbsolute() ? root.relativize(p).toString() : path;
        } catch (RuntimeException e) {
            return path;
        }
    }

    private static Severity mapSeverity(String semgrepSeverity) {
        return switch (semgrepSeverity.toUpperCase(Locale.ROOT)) {
            case "ERROR", "CRITICAL" -> Severity.HIGH;
            case "WARNING"           -> Severity.MEDIUM;
            default                  -> Severity.LOW;
        };
    }

    private static final Map<String, Category> METADATA_CATEGORIES = Map.of(
            "security", Category.SECURITY,
            "architecture", Category.ARCHITECTURE,
            "observability", Category.OBSERVABILITY,
            "performance", Category.PERFORMANCE,
            "quality", Category.QUALITY,
            "reliability", Category.QUALITY);

    /** Trechos do id da regra que indicam segurança quando a regra não declara a categoria. */
    private static final List<String> SECURITY_HINTS = List.of(
            "security", "sql", "injection", "xss", "csrf", "ssrf", "secret", "owasp");

    /**
     * A categoria declarada na regra manda: uma regra de qualidade com "sql" no id (ex.: {@code sentinel-sqlnorma-*})
     * não pode pesar em Segurança. As palavras do id só valem para regras externas sem categoria ou com categoria
     * desconhecida.
     */
    private static Category mapCategory(String checkId, String metadataCategory) {
        for (Map.Entry<String, Category> e : METADATA_CATEGORIES.entrySet()) {
            if (e.getKey().equalsIgnoreCase(metadataCategory.strip())) {
                return e.getValue();
            }
        }
        String lower = checkId.toLowerCase(Locale.ROOT);
        return SECURITY_HINTS.stream().anyMatch(lower::contains) ? Category.SECURITY : Category.QUALITY;
    }
}
