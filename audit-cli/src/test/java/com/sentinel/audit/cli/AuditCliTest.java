package com.sentinel.audit.cli;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/** O CLI contra uma API simulada (HttpServer local). */
class AuditCliTest {

    /** Prazo por requisição nos testes: baixo, para a API muda ser percebida logo. */
    private static final Duration SHORT_REQUEST_TIMEOUT = Duration.ofSeconds(1);
    /** Trava de segurança: sem o prazo no CLI, o teste falha aqui em vez de ficar pendurado. */
    private static final int HANG_GUARD_SECONDS = 20;
    private static final int PROMISED_BODY_BYTES = 100;

    @TempDir
    Path tmp;

    private HttpServer server;
    private final List<String> authHeaders = new ArrayList<>();
    private volatile String auditJson;
    private volatile String findingsJson;
    private volatile String diffJson;
    private volatile String isoJson;
    private volatile int createStatus;
    /** Rota do gate de código novo: 404 simula o servidor antigo, que ainda não a tem. */
    private volatile int gateStatus;
    private volatile String gateJson;
    /** Requisição ("MÉTODO caminho") que a API aceita e nunca responde; {@code null}: responde tudo. */
    private volatile String silentRequest;
    /** Com {@link #silentRequest}: manda o cabeçalho e trava antes do corpo. */
    private volatile boolean sendHeadersBeforeSilence;
    private final List<String> requests = new ArrayList<>();
    /** Status da consulta GET /audits/{id}; quantas das primeiras consultas derrubam a conexão sem responder. */
    private volatile int statusCode;
    private final AtomicInteger dropsRestantes = new AtomicInteger();
    private final List<Duration> esperas = new ArrayList<>();

    @BeforeEach
    void start() throws IOException {
        createStatus = 202;
        gateStatus = 404;
        statusCode = 200;
        dropsRestantes.set(0);
        esperas.clear();
        gateJson = "";
        silentRequest = null;
        sendHeadersBeforeSilence = false;
        auditJson = "{\"id\":5,\"systemName\":\"Portal\",\"branch\":\"main\",\"status\":\"COMPLETED\","
                + "\"riskScore\":{\"overall\":80.0,\"security\":70.0,\"quality\":90.0,\"architecture\":90.0,\"dependencies\":90.0,\"observability\":90.0},"
                + "\"findingsSummary\":{\"CRITICAL\":0,\"HIGH\":1,\"MEDIUM\":0,\"LOW\":0,\"INFO\":0}}";
        findingsJson = "[{\"id\":1,\"severity\":\"HIGH\",\"category\":\"SECURITY\",\"title\":\"X\",\"ruleId\":\"r\",\"filePath\":\"A.java\",\"lineNumber\":3}]";
        diffJson = "{\"hasBaseline\":true,\"baseAuditId\":4,\"newFindings\":[],\"resolvedFindings\":[],\"persistingCount\":1}";
        isoJson = "{\"perfil\":\"padrao\",\"caracteristicas\":[{\"id\":\"security\",\"nome\":\"Segurança\",\"nota\":70.0,\"meta\":90.0,\"atingiu\":false}]}";

        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/v1/audits", ex -> {
            authHeaders.add(ex.getRequestHeaders().getFirst("X-API-Key") + "|" + ex.getRequestHeaders().getFirst("Authorization"));
            String path = ex.getRequestURI().getPath();
            requests.add(ex.getRequestMethod() + " " + ex.getRequestURI());
            if ((ex.getRequestMethod() + " " + path).equals(silentRequest)) {
                if (sendHeadersBeforeSilence) {
                    ex.sendResponseHeaders(200, PROMISED_BODY_BYTES);
                    ex.getResponseBody().flush();   // sem o flush o cabeçalho não sai do servidor
                }
                return;   // sem fechar a troca: a conexão fica aberta, sem resposta
            }
            if (ex.getRequestMethod().equals("POST")) {
                reply(ex, createStatus, createStatus == 202 ? "{\"id\":5}" : "{\"message\":\"nao\"}");
            } else if (path.endsWith("/findings")) {
                reply(ex, 200, findingsJson);
            } else if (path.endsWith("/iso25010")) {
                reply(ex, 200, isoJson);
            } else if (path.endsWith("/new-code-gate")) {
                reply(ex, gateStatus, gateJson);
            } else if (path.endsWith("/diff")) {
                reply(ex, 200, diffJson);
            } else if (dropsRestantes.getAndDecrement() > 0) {
                ex.close();   // derruba a conexão sem responder: o cliente vê IOException
            } else {
                reply(ex, statusCode, statusCode == 200 ? auditJson : "{}");
            }
        });
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private static void reply(HttpExchange ex, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().add("Content-Type", "application/json");
        ex.sendResponseHeaders(status, bytes.length);
        ex.getResponseBody().write(bytes);
        ex.close();
    }

    private int run(String... extra) {
        List<String> args = new ArrayList<>(List.of("--system-id", "1", "--api-url", "http://127.0.0.1:" + server.getAddress().getPort(),
                "--api-key", "segredo"));
        args.addAll(List.of(extra));
        AuditCli.CliArgs parsed = AuditCli.parse(args.toArray(new String[0]));
        AuditCli cli = new AuditCli();
        cli.pollSeconds = 0;
        cli.sleeper = esperas::add;   // não dorme de verdade; registra as esperas
        cli.requestTimeout = SHORT_REQUEST_TIMEOUT;
        return cli.run(parsed);
    }

    @Test
    void sucessoSemLimitesRetornaZeroEEnviaAChaveNosDoisHeaders() {
        assertEquals(0, run());
        assertTrue(authHeaders.stream().allMatch(h -> h.equals("segredo|Bearer segredo")), authHeaders.toString());
    }

    @Test
    void resultadoIncompletoReprovaComCodigoQuatroSalvoAllowIncomplete() {
        auditJson = auditJson.replace("\"status\":\"COMPLETED\"",
                "\"status\":\"COMPLETED\",\"incomplete\":true,\"incompleteReasons\":[\"trivy: falhou\"]");
        assertEquals(4, run());
        assertEquals(0, run("--allow-incomplete"));
        assertEquals(1, run("--fail-below", "90"));              // a reprovação por nota continua valendo
    }

    @Test
    void scoreAbaixoDoLimiteRetornaUm() {
        assertEquals(1, run("--fail-below", "90"));
        assertEquals(0, run("--fail-below", "70"));
    }

    @Test
    void failBelowIsoReprovaQuandoUmaCaracteristicaFicaAbaixoDaMeta() {
        assertEquals(1, run("--fail-below-iso", "security:90"));

        isoJson = "{\"perfil\":\"padrao\",\"caracteristicas\":[{\"id\":\"security\",\"nome\":\"Segurança\",\"nota\":95.0,\"meta\":90.0,\"atingiu\":true}]}";
        assertEquals(0, run("--fail-below-iso", "security:90", "--iso-profile", "financeiro"));
        assertEquals(0, run());                                  // sem a opção, a consulta nem é feita
    }

    @Test
    void failOnFalhaSeHouverFindingNaSeveridadeOuAcima() {
        assertEquals(1, run("--fail-on", "HIGH"));
        assertEquals(1, run("--fail-on", "MEDIUM"));
        findingsJson = "[{\"severity\":\"LOW\",\"title\":\"x\"}]";
        assertEquals(0, run("--fail-on", "HIGH"));
        assertEquals(1, run("--fail-on", "LOW"));
    }

    @Test
    void failOnNewSoConsideraOsNovosEIgnoraPrimeiraAuditoria() {
        assertEquals(0, run("--fail-on-new", "HIGH"));          // há um HIGH, mas ele já existia

        diffJson = "{\"hasBaseline\":true,\"baseAuditId\":4,\"newFindings\":[{\"severity\":\"CRITICAL\"}],\"persistingCount\":1}";
        assertEquals(1, run("--fail-on-new", "HIGH"));

        diffJson = "{\"hasBaseline\":true,\"baseAuditId\":4,\"newFindings\":[{\"severity\":\"LOW\"}],\"persistingCount\":1}";
        assertEquals(0, run("--fail-on-new", "HIGH"));

        diffJson = "{\"hasBaseline\":false,\"newFindings\":[],\"persistingCount\":0}";
        assertEquals(0, run("--fail-on-new", "LOW"));            // sem base: não dá para dizer o que é novo
    }

    private static String gate(String result, String threshold, String blocking) {
        return "{\"auditId\":5,\"result\":\"" + result + "\",\"passed\":" + !"REPROVADO".equals(result)
                + ",\"hasBaseline\":" + !"SEM_BASE".equals(result) + ",\"threshold\":\"" + threshold
                + "\",\"newCount\":2,\"legacyCount\":7,\"blocking\":" + blocking + "}";
    }

    @Test
    void failOnNewUsaOVereditoDoServidorQuandoARotaExiste() {
        gateStatus = 200;
        gateJson = gate("REPROVADO", "HIGH", "[{\"severity\":\"CRITICAL\",\"ruleId\":\"sqli\"},{\"severity\":\"HIGH\"}]");
        assertEquals(1, run("--fail-on-new", "HIGH"));
        assertTrue(requests.contains("GET /api/v1/audits/5/new-code-gate?threshold=HIGH"), requests.toString());
        assertTrue(requests.stream().noneMatch(r -> r.contains("/diff")), "com o veredito do servidor o diff não é consultado: " + requests);
        assertEquals(13, run("--fail-on-new", "HIGH", "--severity-exit-codes"));   // o mais grave dos que barram

        // O servidor é quem decide: aprovado lá é aprovado aqui, mesmo que o diff tenha um novo HIGH.
        diffJson = "{\"hasBaseline\":true,\"baseAuditId\":4,\"newFindings\":[{\"severity\":\"CRITICAL\"}],\"persistingCount\":1}";
        gateJson = gate("APROVADO", "HIGH", "[]");
        assertEquals(0, run("--fail-on-new", "HIGH", "--severity-exit-codes"));

        gateJson = gate("SEM_BASE", "LOW", "[]");
        assertEquals(0, run("--fail-on-new", "LOW"));                                // primeira auditoria: não reprova
    }

    @Test
    void failOnNewComServidorAntigoRecaiNoDiff() {
        diffJson = "{\"hasBaseline\":true,\"baseAuditId\":4,\"newFindings\":[{\"severity\":\"CRITICAL\"}],\"persistingCount\":1}";
        assertEquals(13, run("--fail-on-new", "MEDIUM", "--severity-exit-codes"));   // gate responde 404: rota não existe
        assertTrue(requests.contains("GET /api/v1/audits/5/new-code-gate?threshold=MEDIUM"), requests.toString());
        assertTrue(requests.contains("GET /api/v1/audits/5/diff"), requests.toString());
    }

    @Test
    void failOnNewComErroNoGateDoServidorSaiComDois() {
        gateStatus = 500;
        gateJson = "{\"message\":\"falhou\"}";
        assertEquals(2, run("--fail-on-new", "HIGH"));                               // erro não vira aprovação silenciosa
    }

    @Test
    void failOnScoreDropFuncionaComoCatracaDaNota() {
        diffJson = "{\"hasBaseline\":true,\"baseAuditId\":4,\"newFindings\":[],\"persistingCount\":1,\"scoreDelta\":-3.5}";
        assertEquals(1, run("--fail-on-score-drop", "0"));
        assertEquals(1, run("--fail-on-score-drop", "3"));
        assertEquals(0, run("--fail-on-score-drop", "5"));       // queda dentro do permitido

        diffJson = "{\"hasBaseline\":true,\"baseAuditId\":4,\"newFindings\":[],\"persistingCount\":1,\"scoreDelta\":2.0}";
        assertEquals(0, run("--fail-on-score-drop", "0"));       // a nota subiu

        diffJson = "{\"hasBaseline\":false,\"newFindings\":[],\"persistingCount\":0}";
        assertEquals(0, run("--fail-on-score-drop", "0"));       // sem auditoria anterior: nada a comparar
    }

    @Test
    void gravaSarifJunitEJson() throws Exception {
        Path sarif = tmp.resolve("out/r.sarif");
        Path junit = tmp.resolve("out/r.xml");
        Path json = tmp.resolve("r.json");
        assertEquals(0, run("--sarif", sarif.toString(), "--junit", junit.toString(), "--json", json.toString()));

        assertEquals("2.1.0", new ObjectMapper().readTree(Files.readString(sarif)).path("version").asText());
        assertTrue(Files.readString(junit).contains("<testcase"));
        assertEquals(1, new ObjectMapper().readTree(Files.readString(json)).size());
    }

    @Test
    void severityExitCodesDizASeveridadeMaisGraveQueReprovou() {
        findingsJson = "[{\"severity\":\"MEDIUM\"},{\"severity\":\"HIGH\"},{\"severity\":\"CRITICAL\",\"shadow\":true}]";
        assertEquals(1, run("--fail-on", "MEDIUM"));                                   // sem a opção: 1, como sempre
        assertEquals(12, run("--fail-on", "MEDIUM", "--severity-exit-codes"));         // o CRITICAL em sombra não conta
        assertEquals(12, run("--fail-on", "HIGH", "--severity-exit-codes"));
        assertEquals(0, run("--fail-on", "CRITICAL", "--severity-exit-codes"));

        findingsJson = "[{\"severity\":\"LOW\"}]";
        assertEquals(10, run("--fail-on", "LOW", "--severity-exit-codes"));
    }

    @Test
    void severityExitCodesUsaOsNovosEPrevaleceSobreANota() {
        diffJson = "{\"hasBaseline\":true,\"baseAuditId\":4,\"newFindings\":[{\"severity\":\"CRITICAL\"}],\"persistingCount\":1}";
        assertEquals(13, run("--fail-on-new", "HIGH", "--severity-exit-codes"));
        assertEquals(13, run("--fail-on-new", "HIGH", "--fail-on", "HIGH", "--severity-exit-codes"));   // a pior das duas
        assertEquals(13, run("--fail-on-new", "HIGH", "--fail-below", "90", "--severity-exit-codes"));

        diffJson = "{\"hasBaseline\":true,\"baseAuditId\":4,\"newFindings\":[],\"persistingCount\":1}";
        assertEquals(1, run("--fail-on-new", "HIGH", "--fail-below", "90", "--severity-exit-codes"));   // só a nota reprovou
        assertEquals(0, run("--fail-on-new", "HIGH", "--severity-exit-codes"));
    }

    @Test
    void comentarioDoPrTerminaComOVereditoDoGate() throws Exception {
        Path md = tmp.resolve("pr.md");
        assertEquals(12, run("--fail-on", "HIGH", "--severity-exit-codes", "--pr-comment", md.toString()));
        String texto = Files.readString(md);
        assertTrue(texto.contains("| HIGH |"), texto);                                  // a tabela continua lá
        assertTrue(texto.contains("**Resultado do gate:** ❌ reprovado: o achado mais grave é HIGH (código de saída 12)"), texto);
        assertTrue(texto.contains("o mais grave é HIGH"), texto);

        assertEquals(0, run("--pr-comment", md.toString()));
        texto = Files.readString(md);
        assertTrue(texto.contains("✅ aprovado (código de saída 0)"), texto);
        assertEquals(1, texto.split("Resultado do gate", -1).length - 1, "o arquivo é reescrito a cada execução");
    }

    @Test
    void comentarioDoPrMostraIncompleto() throws Exception {
        auditJson = auditJson.replace("\"status\":\"COMPLETED\"",
                "\"status\":\"COMPLETED\",\"incomplete\":true,\"incompleteReasons\":[\"trivy: falhou\"]");
        Path md = tmp.resolve("pr.md");
        assertEquals(4, run("--pr-comment", md.toString(), "--severity-exit-codes"));
        String texto = Files.readString(md);
        assertTrue(texto.contains("(código de saída 4)"), texto);
        assertTrue(texto.contains("- trivy: falhou"), texto);
    }

    @Test
    void auditoriaFailedRetornaDois() {
        auditJson = "{\"id\":5,\"status\":\"FAILED\",\"errorMessage\":\"IllegalStateException: git clone falhou\"}";
        assertEquals(2, run());
    }

    @Test
    void auditoriaCanceladaRetornaDoisSemEsperarOTimeout() {
        auditJson = "{\"id\":5,\"status\":\"CANCELLED\",\"errorMessage\":\"Cancelada pelo usuário\"}";
        assertEquals(2, run());
    }

    @Test
    void erroNaCriacaoRetornaDois() {
        createStatus = 401;
        assertEquals(2, run());
    }

    @Test
    @Timeout(value = HANG_GUARD_SECONDS, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
    void apiQueNaoRespondeAConsultaDeStatusSaiComDois() {
        silentRequest = "GET /api/v1/audits/5";
        assertEquals(2, run());
    }

    @Test
    @Timeout(value = HANG_GUARD_SECONDS, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
    void apiQueTravaDepoisDoCabecalhoSaiComDois() {
        silentRequest = "GET /api/v1/audits/5";
        sendHeadersBeforeSilence = true;
        assertEquals(2, run());
    }

    @Test
    @Timeout(value = HANG_GUARD_SECONDS, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
    void apiQueNaoRespondeNasDemaisRotasSaiComDois() {
        silentRequest = "POST /api/v1/audits";
        assertEquals(2, run());

        silentRequest = "GET /api/v1/audits/5/findings";
        assertEquals(2, run("--fail-on", "HIGH"));

        silentRequest = "GET /api/v1/audits/5/new-code-gate";
        assertEquals(2, run("--fail-on-new", "HIGH"));
    }

    private long consultasDeStatus() {
        return requests.stream().filter(r -> r.equals("GET /api/v1/audits/5")).count();
    }

    @Test
    void quedaIsoladaDaConexaoNaConsultaDeStatusERepetidaESaiComZero() {
        dropsRestantes.set(2);   // o HttpClient do JDK já refaz um GET sozinho: duas quedas para o CLI ver uma
        assertEquals(0, run());
        assertEquals(3, consultasDeStatus());
        assertTrue(esperas.stream().anyMatch(d -> d.toMillis() > 0), "espera entre as tentativas");
    }

    @Test
    void quedasSeguidasDaConexaoDesistemComDois() {
        dropsRestantes.set(100);
        assertEquals(2, run());
        assertTrue(consultasDeStatus() >= 3);
        assertEquals(2, esperas.stream().filter(d -> d.toMillis() > 0).count());   // espera só entre tentativas
    }

    @Test
    void erroDoServidorNaConsultaERepetidoAteOLimiteEDepoisSaiComDois() {
        statusCode = 503;
        assertEquals(2, run());
        assertEquals(3, consultasDeStatus());
    }

    @Test
    void erroPermanenteNaConsultaDeStatusSaiComDoisSemRepetir() {
        for (int code : new int[] {401, 403, 404}) {
            requests.clear();
            statusCode = code;
            assertEquals(2, run(), "HTTP " + code);
            assertEquals(1, consultasDeStatus(), "HTTP " + code);
        }
    }

    @Test
    void esperaCrescenteComJitterRespeitaOTeto() {
        for (int attempt = 1; attempt <= 20; attempt++) {
            long millis = AuditCli.backoff(attempt).toMillis();
            assertTrue(millis > 0 && millis <= 30_000, "tentativa " + attempt + ": " + millis);
        }
        assertTrue(AuditCli.backoff(1).toMillis() <= 1_000);
    }

    @Test
    void argumentosInvalidosSaoRejeitados() {
        assertThrows(IllegalArgumentException.class, () -> AuditCli.parse(new String[] {}));                                  // sem --system-id
        assertThrows(IllegalArgumentException.class, () -> AuditCli.parse(new String[] {"--system-id", "abc"}));
        assertThrows(IllegalArgumentException.class, () -> AuditCli.parse(new String[] {"--system-id", "1", "--fail-on", "INFO"}));
        assertThrows(IllegalArgumentException.class, () -> AuditCli.parse(new String[] {"--system-id", "1", "--fail-below", "x"}));
        assertThrows(IllegalArgumentException.class, () -> AuditCli.parse(new String[] {"--system-id", "1", "--desconhecido", "x"}));
        assertThrows(IllegalArgumentException.class, () -> AuditCli.parse(new String[] {"--system-id"}));                      // valor faltando
        assertEquals("http://x:8080", AuditCli.parse(new String[] {"--system-id", "1", "--api-url", "http://x:8080/"}).apiUrl);
    }
}
