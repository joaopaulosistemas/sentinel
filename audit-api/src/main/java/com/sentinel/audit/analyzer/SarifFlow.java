package com.sentinel.audit.analyzer;

import tools.jackson.databind.JsonNode;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

/** Evidência do caminho do dado (codeFlows do SARIF) na descrição do achado, e os caminhos de arquivo que o SARIF informa. */
final class SarifFlow {

    private static final String ELLIPSIS = "...";
    /** Coluna {@code Finding.description}: a evidência do codeFlow só entra no que sobra dela. */
    private static final int DESCRIPTION_MAX_CHARS = 2000;
    private static final int FLOW_MAX_STEPS = 10;
    private static final String FLOW_HEADER = "\nCaminho do dado:";
    /** Folga mínima, além do nome do arquivo, para um passo abreviado ainda dizer alguma coisa ("n. :linha  " e um pedaço do código). */
    private static final int MIN_TRUNCATED_STEP_EXTRA = 8;

    private SarifFlow() { }

    /**
     * Acrescenta à descrição os passos de {@code codeFlows[0].threadFlows[0].locations} (SARIF 2.1.0, seção 3.36), um por linha
     * em {@code arquivo:linha  código} (o texto do passo é o código, em {@code location.message} ou ao lado de {@code location}), no máximo {@value #FLOW_MAX_STEPS}. A mensagem original nunca é cortada pela evidência:
     * passo que não cabe nos {@value #DESCRIPTION_MAX_CHARS} caracteres da coluna não entra (o último que cabe pode ser abreviado).
     */
    static String append(String base, JsonNode result, Path projectPath) {
        String head = base.length() > DESCRIPTION_MAX_CHARS ? base.substring(0, DESCRIPTION_MAX_CHARS - ELLIPSIS.length()) + ELLIPSIS : base;
        StringBuilder out = new StringBuilder(head);
        boolean header = false;
        int steps = 0;
        for (JsonNode step : result.path("codeFlows").path(0).path("threadFlows").path(0).path("locations")) {
            if (steps >= FLOW_MAX_STEPS) {
                break;
            }
            FlowStep flowStep = flowStep(step, projectPath);
            if (flowStep == null) {
                continue;
            }
            String entry = "\n" + (steps + 1) + ". " + flowStep.text();
            if (out.length() + entry.length() + headerCost(header) > DESCRIPTION_MAX_CHARS) {
                appendTruncated(out, entry, flowStep.file().length(), header);
                break;
            }
            header = appendHeader(out, header);
            out.append(entry);
            steps++;
        }
        return out.toString();
    }

    /** Um passo do fluxo: arquivo, linha (0 quando a ferramenta não disse) e o código do passo já em uma linha só. */
    private record FlowStep(String file, int line, String code) {
        String text() {
            return file + (line > 0 ? ":" + line : "") + (code.isEmpty() ? "" : "  " + code);
        }
    }

    /** Lê um passo de {@code threadFlows[0].locations}; {@code null} quando o passo não aponta para arquivo nenhum. */
    private static FlowStep flowStep(JsonNode step, Path projectPath) {
        JsonNode loc = step.path("location");
        JsonNode phys = loc.path("physicalLocation");
        String file = relativeUri(projectPath, phys.path("artifactLocation").path("uri").asString(""));
        if (file.isBlank()) {
            return null;
        }
        int line = phys.path("region").path("startLine").asInt(0);
        // a spec põe o texto em location.message; o Joern real o põe ao lado de location, no próprio passo
        String text = loc.path("message").path("text").asString(step.path("message").path("text").asString(""));
        return new FlowStep(file, line, text.strip().replaceAll("\\s+", " "));
    }

    private static int headerCost(boolean header) {
        return header ? 0 : FLOW_HEADER.length();
    }

    /** O passo não cabe inteiro: entra abreviado só se couber ao menos "n. arquivo:linha" e um pedaço do código. */
    private static void appendTruncated(StringBuilder out, String entry, int fileLength, boolean header) {
        int room = DESCRIPTION_MAX_CHARS - out.length() - headerCost(header) - ELLIPSIS.length();
        if (room > fileLength + MIN_TRUNCATED_STEP_EXTRA) {
            appendHeader(out, header);
            out.append(entry, 0, room).append(ELLIPSIS);
        }
    }

    private static boolean appendHeader(StringBuilder out, boolean done) {
        if (!done) {
            out.append(FLOW_HEADER);
        }
        return true;
    }

    static String relativeUri(Path root, String uri) {
        if (uri == null || uri.isBlank()) {
            return "";
        }
        String path = uri;
        if (path.startsWith("file://")) {                       // file:///abs/x  ou  file://host/abs/x
            path = path.substring("file://".length());
            if (!path.startsWith("/")) {
                path = path.substring(Math.max(path.indexOf('/'), 0));
            }
        } else if (path.startsWith("file:")) {                  // file:/abs/x (Checkstyle)
            path = path.substring("file:".length());
        }
        return ExternalTools.relativize(root, percentDecode(path));
    }

    /**
     * {@code artifactLocation.uri} é URI (SARIF 2.1.0, seção 3.4.3): "Caf%C3%A9.java" é "Café.java". Decodifica em UTF-8
     * sem tratar "+" como espaço (isso é de formulário, não de URI); sequência inválida fica como veio.
     */
    private static String percentDecode(String path) {
        if (path.indexOf('%') < 0) {
            return path;
        }
        try {
            return URLDecoder.decode(path.replace("+", "%2B"), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            return path;                                        // "%" solto: não é percent-encoding, é parte do nome
        }
    }
}
