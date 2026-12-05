package com.sentinel.audit.analyzer;

import com.sentinel.audit.config.JsonMappers;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import com.sentinel.audit.model.AuditRun;
import com.sentinel.audit.model.Finding;
import com.sentinel.audit.model.Stack;
import com.sentinel.audit.pack.AuditPolicy;
import com.sentinel.audit.pack.RulePack;
import jakarta.enterprise.context.ApplicationScoped;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

/**
 * Analyzer que executa o Semgrep para detectar problemas de segurança e qualidade.
 * <p>
 * Comportamento:
 * <ul>
 *   <li>Se o Semgrep não estiver instalado, retorna lista vazia e registra um WARNING.</li>
 *   <li>Usa as regras dos pacotes ativos ({@code rules/} de cada pacote) ou o valor de
 *       {@code sentinel.audit.semgrep.config}; na ausência de ambos, usa {@code p/default}.</li>
 *   <li>Roda sempre com {@code --metrics=off}: nenhum dado do código auditado é enviado ao Semgrep.</li>
 *   <li>A saída JSON (stdout) é lida separadamente do stderr, para que avisos não quebrem o parse.</li>
 *   <li>Há timeout; se estourar, o processo é encerrado e a análise é descartada com um WARNING.</li>
 * </ul>
 */
@ApplicationScoped
public class SemgrepAnalyzer implements CodeAnalyzer {

    private static final int FIRST_LINE_MAX_CHARS = 200;


    private static final Logger LOG = Logger.getLogger(SemgrepAnalyzer.class);
    private static final String ANALYZER_NAME = SastEngine.TOOL_NAME;
    private static final String DEFAULT_REGISTRY_CONFIG = "p/default";

    private final ObjectMapper objectMapper = JsonMappers.padrao();

    /** Configs do Semgrep separadas por vírgula (caminhos ou p/...). Vazio = auto-detecção. */
    @ConfigProperty(name = "sentinel.audit.semgrep.config")
    Optional<String> configuredRules;

    @ConfigProperty(name = "sentinel.audit.semgrep.timeout-seconds", defaultValue = "600")
    long timeoutSeconds;

    @Override
    public boolean isAvailable() {
        return isSemgrepAvailable();
    }

    @Override
    public AnalyzerResult analyze(Path projectPath, AuditRun auditRun) {
        return analyze(projectPath, auditRun, null);
    }

    @Override
    public AnalyzerResult analyze(Path projectPath, AuditRun auditRun, AuditPolicy policy) {
        Instant start = Instant.now();
        List<Finding> findings = new ArrayList<>();
        String partial = null;

        if (!isSemgrepAvailable()) {
            LOG.warnf("Nem Opengrep nem Semgrep estão instalados. Análise SAST ignorada para %s", projectPath);
            return new AnalyzerResult(findings, ANALYZER_NAME, Duration.between(start, Instant.now()));
        }

        try {
            List<String> configs = new ArrayList<>(resolveConfigs(policy));
            if (policy != null && policy.localRulesDir() != null) {
                configs.add(policy.localRulesDir().toString());   // regras locais do sistema (observação ou promovidas)
            }
            SemgrepRun run = configs.isEmpty() ? null : runSemgrep(projectPath, configs);
            if (run != null) {
                Outcome outcome = collect(run, projectPath, auditRun);
                findings = outcome.findings();
                partial = outcome.partial();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            LOG.warn("Execução do Semgrep interrompida", e);
            partial = "execução interrompida";
        } catch (Exception e) {
            LOG.errorf(e, "Erro ao executar Semgrep");
            partial = "erro ao executar: " + e.getMessage();
        }

        return new AnalyzerResult(findings, ANALYZER_NAME, Duration.between(start, Instant.now()), partial);
    }

    /** Resultado de uma execução: os findings e a nota de resultado parcial (nula se a saída parece completa). */
    private record Outcome(List<Finding> findings, String partial) { }

    private Outcome collect(SemgrepRun run, Path projectPath, AuditRun auditRun) {
        String partial = run.partial();
        List<Finding> findings = new ArrayList<>();
        if (run.json() != null) {
            String jsonProblem = problemasNoJson(run.json());
            if (jsonProblem != null) {
                partial = partial == null ? jsonProblem : partial + "; " + jsonProblem;
            }
            findings = parseSemgrepOutput(run.json(), projectPath, auditRun);
            LOG.infof("Semgrep encontrou %d findings", findings.size());
        }
        return new Outcome(findings, partial);
    }

    @Override
    public String getName() {
        return ANALYZER_NAME;
    }

    @Override
    public boolean supports(Stack stack) {
        return true;
    }

    /**
     * Procura o motor (Opengrep ou Semgrep) no PATH sem executá-lo: {@code --version} faz uma checagem de
     * versão pela rede e, em redes restritas, pode levar minutos. Ver {@link SastEngine}.
     */
    private boolean isSemgrepAvailable() {
        return SastEngine.find(System.getenv("PATH")).isPresent();
    }

    /**
     * Bibliotecas de terceiros e arquivos gerados: não são código do projeto e inflam o relatório
     * (na calibração, um único projeto trouxe milhares de achados só de jQuery e Ace embutidos).
     */
    static final List<String> VENDORED_EXCLUDES = List.of(
            "node_modules", "vendor", "vendors", "third_party", "thirdparty", "bower_components", "libs",
            "coverage", "lcov-report", "htmlcov",     // relatórios de cobertura (HTML/JS gerado pelo Istanbul, JaCoCo e coverage.py)
            "*.min.js", "*.min.css", "*.bundle.js", "*.pack.js",
            "jquery*.js", "jquery*.css", "font-awesome*.css", "fontawesome*.css", "patternfly*.css", "patternfly*.js",
            "js/bootstrap*.js", "css/bootstrap*.css",
            "static/plugins", "public/plugins", "webapp/plugins");

    /** Saída do Semgrep: o JSON (ou null) e, se a execução não foi limpa, o motivo (resultado possivelmente incompleto). */
    record SemgrepRun(String json, String partial) {
    }

    /**
     * Procura, no JSON do Semgrep, sinais de que parte do código não foi analisada: JSON ilegível, erros de nível
     * "error" (regra inválida, falha interna) e timeouts por arquivo/regra. Avisos de parse parcial (nível "warn")
     * são comuns em código real e não contam.
     *
     * @return descrição do problema, ou {@code null} se a saída parece completa
     */
    static String problemasNoJson(String json) {
        try {
            JsonNode errors = JsonMappers.padrao().readTree(json).path("errors");
            int graves = 0;
            int timeouts = 0;
            String primeiro = null;
            for (JsonNode e : errors) {
                ErrorKind kind = kindOf(e);
                if (kind == ErrorKind.IGNORED) {
                    continue;
                }
                if (kind == ErrorKind.TIMEOUT) {
                    timeouts++;
                } else {
                    graves++;
                }
                if (primeiro == null) {
                    primeiro = firstMessage(e);
                }
            }
            if (graves == 0 && timeouts == 0) {
                return null;
            }
            return describe(graves, timeouts) + " — ex.: " + primeiro;
        } catch (Exception e) {
            return "saída JSON do Semgrep ilegível";
        }
    }

    private static String describe(int graves, int timeouts) {
        return (graves > 0 ? graves + " erro(s) do Semgrep" : "")
                + (graves > 0 && timeouts > 0 ? " e " : "")
                + (timeouts > 0 ? timeouts + " timeout(s) por arquivo/regra" : "");
    }

    private enum ErrorKind { TIMEOUT, SEVERE, IGNORED }

    private static ErrorKind kindOf(JsonNode e) {
        String type = e.path("type").asString("");
        if (type.toLowerCase(java.util.Locale.ROOT).contains("timeout")) {
            return ErrorKind.TIMEOUT;
        }
        return "error".equalsIgnoreCase(e.path("level").asString("")) ? ErrorKind.SEVERE : ErrorKind.IGNORED;
    }

    private static String firstMessage(JsonNode e) {
        String message = e.path("message").asString(e.path("type").asString("")).replaceAll("\\s+", " ");
        return message.length() > FIRST_LINE_MAX_CHARS ? message.substring(0, FIRST_LINE_MAX_CHARS) + "…" : message;
    }

    /**
     * Executa o motor (Opengrep ou Semgrep, ver {@link SastEngine}) e devolve a saída. Em timeout o JSON é nulo e a nota diz isso; com código de saída anormal
     * ainda se aproveita o JSON parcial, mas a nota registra a causa (fim do stderr).
     */
    private SemgrepRun runSemgrep(Path projectPath, List<String> configs) throws IOException, InterruptedException {
        SastEngine.Engine engine = SastEngine.find(System.getenv("PATH"))
                .orElseThrow(() -> new IOException("nem Opengrep nem Semgrep estão no PATH"));
        List<String> command = buildCommand(engine, projectPath, configs);

        Path outputFile = Files.createTempFile("semgrep-out-", ".json");
        Path errFile = Files.createTempFile("semgrep-err-", ".txt");
        try {
            ProcessBuilder pb = new ProcessBuilder(command);
            SastEngine.prepare(pb.environment());
            pb.redirectOutput(outputFile.toFile());               // somente stdout (JSON)
            pb.redirectError(errFile.toFile());                   // stderr nunca contamina o JSON; só o fim vira nota
            Process process = pb.start();

            if (!process.waitFor(timeoutSeconds, TimeUnit.SECONDS)) {
                ProcessTree.destroy(process);
                LOG.warnf("%s excedeu o tempo limite de %ds e foi encerrado", engine.displayName(), timeoutSeconds);
                return new SemgrepRun(null, ExternalTools.falha(-1, timeoutSeconds, null));
            }
            String output = Files.readString(outputFile, StandardCharsets.UTF_8);
            // 0 = ok; 1 = achados (com --error). Outros códigos (ex.: 2 = regra inválida ou arquivo que
            // não pôde ser analisado) ainda podem trazer resultados parciais em JSON: aproveita se houver.
            String partial = null;
            if (process.exitValue() > 1) {
                partial = ExternalTools.falha(process.exitValue(), timeoutSeconds, errFile);
                LOG.warnf("Semgrep %s; usando os resultados parciais, se existirem", partial);
            }
            if (output.isBlank()) {
                return new SemgrepRun(null, partial != null ? partial : "terminou sem produzir saída JSON");
            }
            return new SemgrepRun(output, partial);
        } finally {
            Files.deleteIfExists(outputFile);
            Files.deleteIfExists(errFile);
        }
    }

    /**
     * Linha de comando do motor: configs, exclusões de terceiros, formato JSON, opções de análise (taint entre
     * métodos do mesmo arquivo no Opengrep, ver {@link SastEngine.Engine#analysisFlags()}) e a pasta a analisar.
     */
    static List<String> buildCommand(SastEngine.Engine engine, Path projectPath, List<String> configs) {
        List<String> command = new ArrayList<>();
        command.add(engine.executable().toString());
        for (String config : configs) {
            command.add("--config");
            command.add(config);
        }
        for (String pattern : VENDORED_EXCLUDES) {
            command.add("--exclude");
            command.add(pattern);
        }
        for (String bundle : VendoredCode.vendoredFiles(projectPath)) {
            command.add("--exclude");
            command.add(bundle);
        }
        command.add("--json");
        command.add("--quiet");
        command.addAll(engine.quietFlags());
        command.addAll(engine.analysisFlags());
        command.add("--timeout");
        command.add("60");
        command.add(projectPath.toString());
        return command;
    }

    /**
     * Configs do Semgrep desta auditoria: o que foi configurado à mão; senão as pastas {@code rules/} dos pacotes
     * ativos da política. Lista vazia = nada a rodar (ex.: perfil só com pacotes de arquitetura).
     */
    List<String> resolveConfigs(AuditPolicy policy) {
        List<String> manual = manualConfigs();
        if (!manual.isEmpty()) {
            return manual;
        }
        if (policy == null) {
            LOG.warnf("Sem política de pacotes; usando o conjunto público '%s'", DEFAULT_REGISTRY_CONFIG);
            return List.of(DEFAULT_REGISTRY_CONFIG);
        }
        List<String> dirs = new ArrayList<>();
        for (RulePack pack : policy.packs()) {
            if (pack.rulesDir() != null) {
                dirs.add(pack.rulesDir().toString());
            }
        }
        if (dirs.isEmpty() && "default".equals(policy.profileId()) && policy.packs().isEmpty()) {
            LOG.warnf("Nenhum pacote de regras instalado; usando o conjunto público '%s'", DEFAULT_REGISTRY_CONFIG);
            return List.of(DEFAULT_REGISTRY_CONFIG);
        }
        if (dirs.isEmpty()) {
            LOG.infof("O perfil '%s' não tem pacotes com regras de código; Semgrep não será executado", policy.profileId());
        } else {
            LOG.infof("Semgrep com %d pacote(s) de regras do perfil '%s'", dirs.size(), policy.profileId());
        }
        return dirs;
    }

    /** Configs informadas à mão (separadas por vírgula); vazio se não houver nenhuma. */
    private List<String> manualConfigs() {
        if (configuredRules.isEmpty() || configuredRules.get().isBlank()) {
            return List.of();
        }
        List<String> configs = new ArrayList<>();
        for (String c : configuredRules.get().split(",")) {
            if (!c.isBlank()) {
                configs.add(c.trim());
            }
        }
        return configs;
    }

    List<Finding> parseSemgrepOutput(String jsonOutput, Path projectPath, AuditRun auditRun) {
        List<Finding> findings = new ArrayList<>();
        try {
            JsonNode root = objectMapper.readTree(jsonOutput);
            JsonNode results = root.path("results");
            if (results.isArray()) {
                for (JsonNode result : results) {
                    findings.add(SemgrepMapper.toFinding(result, projectPath, auditRun));
                }
            }
        } catch (Exception e) {
            LOG.warnf("Não foi possível interpretar a saída do Semgrep: %s", e.getMessage());
        }
        return findings;
    }

    static boolean isShadowStatus(String status) {
        return SemgrepMapper.isShadowStatus(status);
    }

    static String extractCwe(JsonNode cwe) {
        return SemgrepMapper.extractCwe(cwe);
    }
}
