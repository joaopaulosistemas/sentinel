package com.sentinel.audit.cli;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * CLI para disparar e acompanhar auditorias do Sentinel Audit Tool.
 *
 * <p>Uso:
 * <pre>
 *   java -jar sentinel-audit-cli.jar \
 *     --system-id 1 \
 *     --branch main \
 *     --api-url http://localhost:8080 \
 *     --api-key $AUDIT_API_KEY \
 *     --fail-below 70 \
 *     --fail-on-new HIGH \
 *     --fail-on-score-drop 0 \
 *     --sarif resultado.sarif --junit resultado.xml \
 *     --gitlab-codequality gl-code-quality-report.json \
 *     --severity-exit-codes
 * </pre>
 *
 * <p>{@code --api-key} é a chave da API do Audit Tool (também lida de {@code AUDIT_API_KEY}),
 * e não o token do Git. O repositório é o cadastrado no sistema ({@code --repo} é apenas informativo).
 *
 * <p>Códigos de saída (contrato completo em {@link ExitCodes}):
 * <ul>
 *   <li>{@code 0} — Auditoria concluída com sucesso (score >= threshold ou threshold não definido)</li>
 *   <li>{@code 1} — Score abaixo de {@code --fail-below}, queda da nota, meta ISO, ou findings que violam
 *       {@code --fail-on} / {@code --fail-on-new} (sem {@code --severity-exit-codes})</li>
 *   <li>{@code 2} — Auditoria falhou ou foi cancelada (status FAILED/CANCELLED) ou erro de comunicação</li>
 *   <li>{@code 3} — Timeout aguardando conclusão da auditoria</li>
 *   <li>{@code 4} — Resultado incompleto sem {@code --allow-incomplete}</li>
 *   <li>{@code 10..13} — Com {@code --severity-exit-codes}: reprovado por achado; o código diz a severidade
 *       mais grave que reprovou (10 LOW, 11 MEDIUM, 12 HIGH, 13 CRITICAL). Prevalece sobre o código 1.</li>
 * </ul>
 */
@SuppressWarnings("PMD.SystemPrintln") // a saída do CLI É o produto: o resultado vai para o terminal e para o log do CI
public class AuditCli {

    private static final int CONNECT_TIMEOUT_SECONDS = 30;
    private static final int REQUEST_TIMEOUT_SECONDS = 60;
    private static final int HTTP_OK = 200;
    private static final int HTTP_ACCEPTED = 202;
    private static final int HTTP_NOT_FOUND = 404;
    private static final int HTTP_REQUEST_TIMEOUT = 408;
    private static final int HTTP_TOO_MANY_REQUESTS = 429;
    private static final int HTTP_SERVER_ERROR = 500;

    /** Falhas transitórias seguidas na consulta de status antes de desistir (a consulta é GET: idempotente). */
    private static final int MAX_CONSECUTIVE_POLL_FAILURES = 3;
    private static final long BACKOFF_BASE_MILLIS = 1_000L;
    private static final long BACKOFF_MAX_MILLIS = 30_000L;
    private static final int BACKOFF_MAX_SHIFT = 10;


    private static final int POLL_INTERVAL_SECONDS = 10;
    private static final int MAX_WAIT_MINUTES      = 15;
    private static final int MAX_POLLS             = (MAX_WAIT_MINUTES * 60) / POLL_INTERVAL_SECONDS;

    /** Intervalo entre consultas de status (os testes usam 0). */
    int pollSeconds = POLL_INTERVAL_SECONDS;

    /** Prazo de cada requisição à API, do envio ao fim do corpo (os testes usam um prazo curto). */
    Duration requestTimeout = Duration.ofSeconds(REQUEST_TIMEOUT_SECONDS);

    /** Espera entre tentativas; os testes trocam por uma que não dorme. */
    @FunctionalInterface
    interface Sleeper {
        void sleep(Duration duration) throws InterruptedException;
    }

    Sleeper sleeper = Thread::sleep;

    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;

    public AuditCli() {
        this.httpClient    = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(CONNECT_TIMEOUT_SECONDS))
                .build();
        this.objectMapper  = new ObjectMapper();
    }

    /**
     * Ponto de entrada principal.
     *
     * @param args argumentos da linha de comando
     */
    public static void main(String[] args) {
        CliArgs cliArgs = parseArgs(args);
        AuditCli cli    = new AuditCli();
        int exitCode    = cli.run(cliArgs);
        System.exit(exitCode);
    }

    /**
     * Executa o fluxo completo: cria auditoria → polling → imprime resumo → retorna exit code.
     *
     * @param args argumentos parseados
     * @return exit code conforme {@link ExitCodes} (0 = sucesso, 1 = gate reprovado, 2 = falha, 3 = timeout,
     *         4 = resultado incompleto, 10..13 = reprovado por achado com {@code --severity-exit-codes})
     */
    public int run(CliArgs args) {
        try {
            ConsoleReport.header(args);

            long auditRunId = createAudit(args);
            System.out.printf("Auditoria criada com ID: %d%n", auditRunId);
            System.out.println("Aguardando conclusão...");

            JsonNode finalResult = pollUntilComplete(args.apiUrl, auditRunId, args.token);

            if (finalResult == null) {
                System.err.println("Timeout: auditoria não concluída em " + MAX_WAIT_MINUTES + " minutos.");
                return ExitCodes.TIMEOUT;
            }
            Integer abnormalExit = exitForAbnormalEnd(finalResult);
            if (abnormalExit != null) {
                return abnormalExit;
            }

            ConsoleReport.summary(finalResult);
            return verdict(args, finalResult, auditRunId);

        } catch (Exception e) {
            System.err.println("Erro ao executar auditoria: " + e.getMessage());
            return ExitCodes.ERROR;
        }
    }

    /** Aplica os critérios de aprovação (nota, achados, queda, incompleto) e devolve o código de saída. */
    private int verdict(CliArgs args, JsonNode finalResult, long auditRunId) throws Exception {
        JsonNode findings = null;
        if (needsFindings(args)) {
            findings = fetchFindings(args, auditRunId);
            ReportFiles.writeAll(args, findings, auditRunId, objectMapper);
        }

        // Todas as verificações rodam (cada uma explica sua falha); basta uma para reprovar.
        List<String> reasons = new ArrayList<>();
        boolean failed = failedBelowScore(args, finalResult, reasons);
        String worst = ExitCodes.worse(failedOnFindings(args, findings, reasons),
                failedOnNewFindings(args, auditRunId, reasons));
        failed |= worst != null;
        failed |= failedOnScoreDrop(args, auditRunId, reasons);
        failed |= failedBelowIso(args, auditRunId, reasons);

        int code = exitCode(args, failed, worst, finalResult);
        if (code == ExitCodes.INCOMPLETE) {
            reportIncomplete(finalResult, reasons);
        } else if (code == ExitCodes.OK) {
            System.out.println("\nAuditoria concluída com sucesso.");
        }
        appendVerdictToComment(args, code, reasons);
        return code;
    }

    /**
     * Decide o código de saída: com {@code --severity-exit-codes}, a reprovação por achado diz a severidade
     * mais grave (e prevalece sobre o código 1); sem a opção, toda reprovação é 1. Incompleto só conta se nada reprovou.
     */
    static int exitCode(CliArgs args, boolean failed, String worstSeverity, JsonNode finalResult) {
        if (args.severityExitCodes && worstSeverity != null) {
            return ExitCodes.forSeverity(worstSeverity);
        }
        if (failed) {
            return ExitCodes.GATE_FAILED;
        }
        if (!args.allowIncomplete && finalResult.path("incomplete").asBoolean(false)) {
            return ExitCodes.INCOMPLETE;
        }
        return ExitCodes.OK;
    }

    /** O comentário do PR termina com o veredito do gate, para quem lê o PR não precisar abrir o log. */
    private static void appendVerdictToComment(CliArgs args, int code, List<String> reasons) throws Exception {
        if (args.prCommentFile == null) {
            return;
        }
        Path path = Path.of(args.prCommentFile).toAbsolutePath();
        if (Files.exists(path)) {
            Files.writeString(path, MarkdownWriter.verdict(code, reasons), StandardCharsets.UTF_8,
                    java.nio.file.StandardOpenOption.APPEND);
        }
    }

    /** Registra o motivo da reprovação: vai para o log (stderr) e para o comentário do PR. */
    private static void fail(List<String> reasons, String message) {
        System.err.println("\nFALHA: " + message);
        reasons.add(message);
    }

    /** A nota de uma auditoria incompleta pode estar otimista: por padrão ela não passa no gate. */
    private static void reportIncomplete(JsonNode finalResult, List<String> reasons) {
        fail(reasons, "resultado INCOMPLETO; a nota pode estar mais alta do que a realidade.");
        finalResult.path("incompleteReasons").forEach(r -> {
            System.err.println("  - " + r.asText());
            reasons.add(r.asText());
        });
        System.err.println("Corrija os analisadores ou use --allow-incomplete para aceitar.");
    }

    /** Auditoria cancelada ou que falhou: avisa e devolve o código de saída; {@code null} se terminou normalmente. */
    private static Integer exitForAbnormalEnd(JsonNode finalResult) {
        String status = finalResult.path("status").asText();
        if ("CANCELLED".equals(status)) {
            System.err.println("Auditoria CANCELADA antes de terminar.");
            return ExitCodes.ERROR;
        }
        if ("FAILED".equals(status)) {
            String reason = finalResult.path("errorMessage").asText("");
            System.err.println("Auditoria FALHOU." + (reason.isBlank() ? "" : " Motivo: " + reason));
            return ExitCodes.ERROR;
        }
        return null;
    }

    /** Relatórios e --fail-on precisam da lista de achados. */
    private static boolean needsFindings(CliArgs args) {
        return wantsReportFile(args) || args.failOn != null;
    }

    private static boolean wantsReportFile(CliArgs args) {
        return args.sarifFile != null || args.junitFile != null || args.jsonFile != null
                || args.prCommentFile != null || args.gitlabCodeQualityFile != null;
    }

    private static boolean failedBelowScore(CliArgs args, JsonNode finalResult, List<String> reasons) {
        if (args.failBelow == null) {
            return false;
        }
        double overall = finalResult.path("riskScore").path("overall").asDouble(-1);
        if (overall >= 0 && overall < args.failBelow) {
            fail(reasons, String.format("score %.2f está abaixo do threshold %.2f", overall, args.failBelow));
            return true;
        }
        return false;
    }

    /** {@code --fail-on}: devolve a severidade mais grave que reprovou, ou {@code null}. */
    private static String failedOnFindings(CliArgs args, JsonNode findings, List<String> reasons) {
        if (args.failOn == null) {
            return null;
        }
        long count = Severities.countAtLeast(findings, args.failOn);
        if (count > 0) {
            String worst = ExitCodes.worstAtLeast(findings, args.failOn);
            fail(reasons, String.format("%d finding(s) com severidade %s ou maior (--fail-on %s); o mais grave é %s",
                    count, args.failOn, args.failOn, worst));
            return worst;
        }
        return null;
    }

    /**
     * {@code --fail-on-new}: devolve a severidade mais grave entre os achados novos que reprovaram, ou {@code null}.
     * Usa o veredito do servidor ({@code GET /audits/{id}/new-code-gate}), para o CI e a tela dizerem a mesma coisa;
     * com servidor antigo, sem a rota (HTTP 404), recai na comparação ({@code /diff}) e decide aqui, como antes.
     */
    private String failedOnNewFindings(CliArgs args, long auditRunId, List<String> reasons) throws Exception {
        if (args.failOnNew == null) {
            return null;
        }
        JsonNode gate = fetchJsonOrNull(args, "/api/v1/audits/" + auditRunId + "/new-code-gate?threshold="
                + java.net.URLEncoder.encode(args.failOnNew, StandardCharsets.UTF_8));
        return gate == null ? failedOnNewFindingsByDiff(args, auditRunId, reasons) : failedOnServerGate(args, gate, reasons);
    }

    /** O veredito do gate de código novo calculado pelo servidor: reprova só se ele reprovou. */
    static String failedOnServerGate(CliArgs args, JsonNode gate, List<String> reasons) {
        String result = gate.path("result").asText("");
        if ("SEM_BASE".equals(result)) {
            System.out.println("\n--fail-on-new ignorado: primeira auditoria desta branch (sem base de comparação).");
            return null;
        }
        if (!"REPROVADO".equals(result)) {
            return null;
        }
        JsonNode blocking = gate.path("blocking");
        String threshold = gate.path("threshold").asText(args.failOnNew);
        String worst = ExitCodes.worstAtLeast(blocking, threshold);
        fail(reasons, String.format("%d finding(s) NOVO(S) com severidade %s ou maior (gate de código novo: %d novo(s), %d legado(s)); o mais grave é %s",
                blocking.size(), threshold, gate.path("newCount").asInt(), gate.path("legacyCount").asInt(), worst));
        // Reprovado sem achado legível (resposta inesperada): reprova assim mesmo, pelo pedido.
        return worst != null ? worst : threshold;
    }

    /** Servidor antigo, sem a rota do gate: decide pela comparação com a auditoria anterior. */
    private String failedOnNewFindingsByDiff(CliArgs args, long auditRunId, List<String> reasons) throws Exception {
        JsonNode diff = fetchJson(args, "/api/v1/audits/" + auditRunId + "/diff");
        if (!diff.path("hasBaseline").asBoolean(false)) {
            System.out.println("\n--fail-on-new ignorado: primeira auditoria desta branch (sem base de comparação).");
            return null;
        }
        JsonNode newFindings = diff.path("newFindings");
        long count = Severities.countAtLeast(newFindings, args.failOnNew);
        if (count > 0) {
            String worst = ExitCodes.worstAtLeast(newFindings, args.failOnNew);
            fail(reasons, String.format("%d finding(s) NOVO(S) com severidade %s ou maior desde a auditoria #%d; o mais grave é %s",
                    count, args.failOnNew, diff.path("baseAuditId").asLong(), worst));
            return worst;
        }
        return null;
    }

    /** Metas por característica da ISO/IEC 25010: reprova se alguma nota ficou abaixo da meta pedida. */
    private boolean failedBelowIso(CliArgs args, long auditRunId, List<String> reasons) throws Exception {
        if (args.failBelowIso == null || args.failBelowIso.isBlank()) {
            return false;
        }
        String query = "?metas=" + java.net.URLEncoder.encode(args.failBelowIso, StandardCharsets.UTF_8)
                + (args.isoProfile == null ? "" : "&perfil=" + java.net.URLEncoder.encode(args.isoProfile, StandardCharsets.UTF_8));
        JsonNode iso = fetchJson(args, "/api/v1/audits/" + auditRunId + "/iso25010" + query);
        boolean failed = false;
        for (JsonNode c : iso.path("caracteristicas")) {
            if (c.path("atingiu").isBoolean() && !c.path("atingiu").asBoolean()) {
                fail(reasons, String.format("%s (ISO/IEC 25010) com nota %.1f, abaixo da meta %.1f (--fail-below-iso)",
                        c.path("nome").asText(c.path("id").asText()), c.path("nota").asDouble(), c.path("meta").asDouble()));
                failed = true;
            }
        }
        return failed;
    }

    /** Catraca da nota: reprova se ela caiu mais que o permitido em relação à auditoria anterior. */
    private boolean failedOnScoreDrop(CliArgs args, long auditRunId, List<String> reasons) throws Exception {
        if (args.failOnScoreDrop == null) {
            return false;
        }
        JsonNode diff = fetchJson(args, "/api/v1/audits/" + auditRunId + "/diff");
        JsonNode delta = diff.path("scoreDelta");
        if (!diff.path("hasBaseline").asBoolean(false) || !delta.isNumber()) {
            System.out.println("\n--fail-on-score-drop ignorado: sem auditoria anterior para comparar.");
            return false;
        }
        double drop = -delta.asDouble();
        if (drop > args.failOnScoreDrop) {
            fail(reasons, String.format("a nota caiu %.2f ponto(s) desde a auditoria #%d (permitido: %.2f)",
                    drop, diff.path("baseAuditId").asLong(), args.failOnScoreDrop));
            return true;
        }
        return false;
    }

    private JsonNode fetchJson(CliArgs args, String path) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder().uri(URI.create(args.apiUrl + path)).GET();
        addAuth(builder, args.token);
        HttpResponse<String> response = DeadlineHttp.send(httpClient, builder.build(), requestTimeout);
        if (response.statusCode() != HTTP_OK) {
            throw new IllegalStateException("Falha ao consultar " + path + " (HTTP " + response.statusCode() + ")");
        }
        return objectMapper.readTree(response.body());
    }

    /** Como {@link #fetchJson}, mas devolve {@code null} quando a rota não existe (HTTP 404: servidor antigo). */
    private JsonNode fetchJsonOrNull(CliArgs args, String path) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder().uri(URI.create(args.apiUrl + path)).GET();
        addAuth(builder, args.token);
        HttpResponse<String> response = DeadlineHttp.send(httpClient, builder.build(), requestTimeout);
        if (response.statusCode() == HTTP_NOT_FOUND) {
            return null;
        }
        if (response.statusCode() != HTTP_OK) {
            throw new IllegalStateException("Falha ao consultar " + path + " (HTTP " + response.statusCode() + ")");
        }
        return objectMapper.readTree(response.body());
    }

    private JsonNode fetchFindings(CliArgs args, long auditRunId) throws Exception {
        return fetchJson(args, "/api/v1/audits/" + auditRunId + "/findings");
    }

    /** Envia a chave em X-API-Key e Authorization: Bearer (a API aceita qualquer um dos dois). */
    private static void addAuth(HttpRequest.Builder builder, String token) {
        if (token != null && !token.isBlank()) {
            builder.header("X-API-Key", token);
            builder.header("Authorization", "Bearer " + token);
        }
    }

    private long createAudit(CliArgs args) throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("systemId",    Long.parseLong(args.systemId));
        body.put("branch",      args.branch);
        if (args.baseRef != null) {
            body.put("baseRef", args.baseRef);
        }
        body.put("triggeredBy", "sentinel-audit-cli");

        String json = objectMapper.writeValueAsString(body);

        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(URI.create(args.apiUrl + "/api/v1/audits"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json));

        addAuth(builder, args.token);

        HttpResponse<String> response = DeadlineHttp.send(httpClient, builder.build(), requestTimeout);

        if (response.statusCode() != HTTP_ACCEPTED) {
            throw new IllegalStateException("Falha ao criar auditoria (HTTP " + response.statusCode() + "): " + response.body());
        }

        JsonNode responseBody = objectMapper.readTree(response.body());
        return responseBody.path("id").asLong();
    }

    private JsonNode pollUntilComplete(String apiUrl, long auditRunId, String token) throws Exception {
        int consecutiveFailures = 0;
        int poll = 0;
        while (poll < MAX_POLLS) {
            sleeper.sleep(Duration.ofSeconds(pollSeconds));

            HttpRequest.Builder requestBuilder = HttpRequest.newBuilder()
                    .uri(URI.create(apiUrl + "/api/v1/audits/" + auditRunId))
                    .GET();
            addAuth(requestBuilder, token);

            HttpResponse<String> response = null;
            try {
                response = DeadlineHttp.send(httpClient, requestBuilder.build(), requestTimeout);
            } catch (IOException e) {
                System.err.printf("Erro de rede ao consultar auditoria: %s%n", e.getMessage());
            }

            if (response == null || isTransient(response.statusCode())) {
                consecutiveFailures++;
                if (response != null) {
                    System.err.printf("Erro ao consultar auditoria (HTTP %d)%n", response.statusCode());
                }
                if (consecutiveFailures >= MAX_CONSECUTIVE_POLL_FAILURES) {
                    throw new IllegalStateException("consulta de status falhou " + consecutiveFailures + " vezes seguidas");
                }
                sleeper.sleep(backoff(consecutiveFailures));
                continue;
            }
            if (response.statusCode() != HTTP_OK) {
                throw new IllegalStateException("Erro permanente ao consultar auditoria (HTTP " + response.statusCode() + ")");
            }
            consecutiveFailures = 0;
            poll++;

            JsonNode result = objectMapper.readTree(response.body());
            String status   = result.path("status").asText();

            System.out.printf("[%d/%d] Status: %s%n", poll, MAX_POLLS, status);

            if ("COMPLETED".equals(status) || "FAILED".equals(status) || "CANCELLED".equals(status)) {
                return result;
            }
        }

        return null; // timeout
    }

    /** Erro que vale repetir: servidor indisponível, limite de taxa ou tempo esgotado (não 401/403/404). */
    private static boolean isTransient(int statusCode) {
        return statusCode >= HTTP_SERVER_ERROR || statusCode == HTTP_TOO_MANY_REQUESTS || statusCode == HTTP_REQUEST_TIMEOUT;
    }

    /** Espera exponencial (1s, 2s, 4s... até 30s) com jitter sobre o teto da tentativa. */
    static Duration backoff(int attempt) {
        long ceiling = Math.min(BACKOFF_MAX_MILLIS, BACKOFF_BASE_MILLIS << Math.min(attempt - 1, BACKOFF_MAX_SHIFT));
        return Duration.ofMillis(ThreadLocalRandom.current().nextLong(ceiling / 2, ceiling + 1));
    }

    /**
     * Parseia os argumentos da linha de comando.
     *
     * @param args array de strings da linha de comando
     * @return objeto {@link CliArgs} com os valores parseados
     */
    static CliArgs parseArgs(String[] args) {
        try {
            return parse(args);
        } catch (IllegalArgumentException e) {
            System.err.println(e.getMessage());
            System.err.println(CliParser.USAGE);
            System.exit(ExitCodes.ERROR);
            return null; // inalcançável
        }
    }

    /** Versão testável de {@link #parseArgs}: lança {@link IllegalArgumentException} em vez de encerrar o processo. */
    static CliArgs parse(String[] args) {
        return CliParser.parse(args);
    }

    /**
     * Contêiner para os argumentos CLI parseados.
     */
    static class CliArgs {
        String repo;
        String branch;
        String systemId;
        String apiUrl;
        String token;
        Double failBelow;
        String failOn;
        String failOnNew;
        Double failOnScoreDrop;
        String failBelowIso;
        String isoProfile;
        String sarifFile;
        String junitFile;
        String gitlabCodeQualityFile;
        String jsonFile;
        String baseRef;
        String prCommentFile;
        boolean allowIncomplete;
        boolean severityExitCodes;
    }
}
