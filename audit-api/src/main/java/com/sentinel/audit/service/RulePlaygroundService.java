package com.sentinel.audit.service;

import com.sentinel.audit.config.JsonMappers;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import com.sentinel.audit.analyzer.SastEngine;
import com.sentinel.audit.pack.PackLoader;
import jakarta.enterprise.context.ApplicationScoped;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/**
 * Laboratório de regras: valida uma regra Semgrep (as mesmas checagens do carregador de pacotes) e a executa de
 * verdade sobre um trecho de código, para o autor ver o que casa antes de publicar o pacote.
 * Entradas pequenas, sem acesso ao projeto de ninguém, com limite de tempo e de execuções simultâneas.
 */
@ApplicationScoped
public class RulePlaygroundService {

    private static final int DEFAULT_TIMEOUT_SECONDS = 30;
    private static final int ENGINE_ERROR_MAX_CHARS = 300;
    private static final long NANOS_PER_MILLI = 1_000_000;


    private static final Logger LOG = Logger.getLogger(RulePlaygroundService.class);
    private static final ObjectMapper MAPPER = JsonMappers.padrao();

    public static final int MAX_RULE_CHARS = 20_000;
    public static final int MAX_CODE_CHARS = 100_000;
    private static final int MAX_MATCHES = 200;

    /** extensão informada -> nome do arquivo analisado */
    static final Map<String, String> FILES = Map.ofEntries(
            Map.entry("java", "Code.java"), Map.entry("ts", "code.ts"), Map.entry("tsx", "code.tsx"),
            Map.entry("js", "code.js"), Map.entry("jsx", "code.jsx"), Map.entry("py", "code.py"),
            Map.entry("go", "code.go"), Map.entry("rb", "code.rb"), Map.entry("php", "code.php"),
            Map.entry("cs", "Code.cs"), Map.entry("kt", "Code.kt"), Map.entry("sh", "code.sh"),
            Map.entry("yaml", "code.yaml"), Map.entry("json", "code.json"), Map.entry("tf", "main.tf"),
            Map.entry("dockerfile", "Dockerfile"));

    public record Match(@Schema(description = "Regra que casou.") String ruleId, @Schema(description = "Linha inicial.") int line, @Schema(description = "Linha final.") int endLine, @Schema(description = "Severidade.") String severity, @Schema(description = "Mensagem da regra.") String message, @Schema(description = "Trecho que casou.") String snippet) {}

    public record Result(@Schema(description = "A regra é válida.") boolean valid, @Schema(description = "Erros de validação da regra.") List<String> errors, @Schema(description = "Avisos de validação.") List<String> warnings, @Schema(description = "Trechos que a regra encontrou.") List<Match> matches,
                         @Schema(description = "Erros do motor ao executar.") List<String> engineErrors, @Schema(description = "Duração, em milissegundos.") long millis) {}

    /** Já há execuções demais em andamento. */
    public static final class BusyException extends RuntimeException {
        public BusyException() {
            super("O laboratório está ocupado; tente novamente em instantes");
        }
    }

    /** Semgrep não está instalado ou o recurso está desligado. */
    public static final class UnavailableException extends RuntimeException {
        public UnavailableException(String message) {
            super(message);
        }
    }

    @ConfigProperty(name = "sentinel.audit.playground.enabled", defaultValue = "true")
    boolean enabled = true;

    @ConfigProperty(name = "sentinel.audit.playground.timeout-seconds", defaultValue = "30")
    int timeoutSeconds = DEFAULT_TIMEOUT_SECONDS;

    /** Substituível em testes. */
    String pathEnv = System.getenv("PATH");

    final Semaphore slots = new Semaphore(2);

    public Result run(String ruleYaml, String code, String extension) {
        if (!enabled) {
            throw new UnavailableException("O laboratório de regras está desligado (sentinel.audit.playground.enabled)");
        }
        String fileName = validateInput(ruleYaml, code, extension);
        SastEngine.Engine semgrep = SastEngine.find(pathEnv).orElse(null);
        if (semgrep == null) {
            throw new UnavailableException("Nem Opengrep nem Semgrep estão instalados neste servidor");
        }
        if (!slots.tryAcquire()) {
            throw new BusyException();
        }
        Path dir = null;
        long t0 = System.nanoTime();
        try {
            dir = Files.createTempDirectory("pg-");
            return runIn(dir, new Job(ruleYaml, code, fileName, semgrep), t0);
        } catch (IOException e) {
            throw new IllegalStateException("Falha ao preparar a execução: " + e.getMessage(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Execução interrompida", e);
        } finally {
            slots.release();
            deleteQuietly(dir);
        }
    }

    /** Valida a regra, o código e a extensão; devolve o nome do arquivo de código a criar. */
    private static String validateInput(String ruleYaml, String code, String extension) {
        if (ruleYaml == null || ruleYaml.isBlank()) {
            throw new IllegalArgumentException("Informe a regra");
        }
        if (code == null) {
            throw new IllegalArgumentException("Informe o código");
        }
        if (ruleYaml.length() > MAX_RULE_CHARS) {
            throw new IllegalArgumentException("Regra grande demais (máximo " + MAX_RULE_CHARS + " caracteres)");
        }
        if (code.length() > MAX_CODE_CHARS) {
            throw new IllegalArgumentException("Código grande demais (máximo " + MAX_CODE_CHARS + " caracteres)");
        }
        String fileName = FILES.get(extension == null ? "" : extension.toLowerCase(java.util.Locale.ROOT));
        if (fileName == null) {
            throw new IllegalArgumentException("Extensão não suportada: " + extension + " (use " + String.join(", ", new java.util.TreeSet<>(FILES.keySet())) + ")");
        }
        return fileName;
    }

    /** O que executar: regra, código, nome do arquivo de código e o executável do Semgrep. */
    private record Job(String ruleYaml, String code, String fileName, SastEngine.Engine semgrep) { }

    private Result runIn(Path dir, Job job, long t0) throws IOException, InterruptedException {
        Path pack = dir.resolve("pack");
        Files.createDirectories(pack.resolve("rules"));
        Files.writeString(pack.resolve("pack.yml"), "id: playground\nname: Playground\nversion: 1.0.0\n", StandardCharsets.UTF_8);
        Files.writeString(pack.resolve("rules/rule.yml"), job.ruleYaml(), StandardCharsets.UTF_8);

        PackLoader.Report report = PackLoader.inspect(pack);
        List<String> warnings = report.warnings().stream().filter(w -> !w.contains("sem caso de teste")).toList();
        if (!report.errors().isEmpty()) {
            return new Result(false, report.errors(), warnings, List.of(), List.of(), millis(t0));
        }

        Path target = dir.resolve("src");
        Files.createDirectories(target);
        Files.writeString(target.resolve(job.fileName()), job.code(), StandardCharsets.UTF_8);
        JsonNode out = execute(job.semgrep(), pack.resolve("rules/rule.yml"), target.resolve(job.fileName()), dir);
        return parse(out, job.code(), warnings, millis(t0));
    }

    /**
     * Linha de comando do laboratório. Usa as mesmas opções de análise da auditoria
     * ({@link SastEngine.Engine#analysisFlags()}, como o {@code SemgrepAnalyzer}): no Opengrep o taint segue o dado
     * pelos métodos do mesmo arquivo, e o que o autor vê aqui é o que a auditoria vai achar.
     */
    static List<String> command(SastEngine.Engine engine, Path rule, Path file) {
        List<String> cmd = new ArrayList<>(List.of(engine.executable().toString(), "--config", rule.toString(), "--json", "--quiet"));
        cmd.addAll(engine.quietFlags());
        cmd.addAll(engine.analysisFlags());
        cmd.addAll(List.of("--no-git-ignore", "--timeout", "5", "--max-memory", "1000", file.toString()));
        return cmd;
    }

    private JsonNode execute(SastEngine.Engine semgrep, Path rule, Path file, Path work) throws IOException, InterruptedException {
        List<String> cmd = command(semgrep, rule, file);
        Path outFile = work.resolve("out.json");
        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.directory(work.toFile());
        SastEngine.prepare(pb.environment());
        pb.redirectOutput(outFile.toFile());
        pb.redirectError(ProcessBuilder.Redirect.DISCARD);
        Process p = pb.start();
        if (!p.waitFor(timeoutSeconds, TimeUnit.SECONDS)) {
            p.descendants().forEach(ProcessHandle::destroyForcibly);
            p.destroyForcibly();
            throw new IllegalStateException("A execução passou de " + timeoutSeconds + "s e foi encerrada; simplifique a regra");
        }
        String json = Files.readString(outFile, StandardCharsets.UTF_8);
        if (json.isBlank()) {
            throw new IllegalStateException("O Semgrep não devolveu resultado (código " + p.exitValue() + ")");
        }
        try {
            return MAPPER.readTree(json);
        } catch (tools.jackson.core.JacksonException e) {
            // no Jackson 3 a falha de leitura não é mais IOException; o chamador trata IOException
            throw new IOException("Saída do Semgrep não é JSON válido: " + e.getMessage(), e);
        }
    }

    static Result parse(JsonNode out, String code, List<String> warnings, long millis) {
        String[] lines = code.split("\n", -1);
        List<Match> matches = new ArrayList<>();
        for (JsonNode r : out.path("results")) {
            if (matches.size() >= MAX_MATCHES) {
                break;
            }
            String id = r.path("check_id").asString("");
            id = id.substring(id.lastIndexOf('.') + 1);
            int line = r.path("start").path("line").asInt(0);
            int end = r.path("end").path("line").asInt(line);
            StringBuilder snippet = new StringBuilder();
            for (int i = Math.max(1, line); i <= Math.min(end, lines.length) && i < line + 10; i++) {
                snippet.append(lines[i - 1]).append('\n');
            }
            matches.add(new Match(id, line, end, r.path("extra").path("severity").asString(""),
                    r.path("extra").path("message").asString(""), snippet.toString().stripTrailing()));
        }
        List<String> engineErrors = new ArrayList<>();
        for (JsonNode e : out.path("errors")) {
            String msg = e.path("message").asString(e.path("type").asString("erro"));
            engineErrors.add(msg.length() > ENGINE_ERROR_MAX_CHARS ? msg.substring(0, ENGINE_ERROR_MAX_CHARS - "...".length()) + "..." : msg);
        }
        return new Result(true, List.of(), warnings, matches, engineErrors, millis);
    }

    private static long millis(long t0) {
        return (System.nanoTime() - t0) / NANOS_PER_MILLI;
    }

    private static void deleteQuietly(Path dir) {
        if (dir == null) {
            return;
        }
        try (Stream<Path> walk = Files.walk(dir)) {
            walk.sorted(Comparator.reverseOrder()).forEach(p -> {
                try {
                    Files.deleteIfExists(p);
                } catch (IOException ignored) {
                    // limpeza best-effort
                }
            });
        } catch (IOException e) {
            LOG.debugf("Não foi possível limpar %s: %s", dir, e.getMessage());
        }
    }
}
