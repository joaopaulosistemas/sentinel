package com.sentinel.audit.analyzer;

import com.sentinel.audit.config.JsonMappers;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import com.sentinel.audit.model.AuditRun;
import com.sentinel.audit.model.Category;
import com.sentinel.audit.model.Finding;
import com.sentinel.audit.pack.PathRole;
import com.sentinel.audit.model.Severity;
import com.sentinel.audit.model.Stack;
import com.sentinel.audit.pack.AuditPolicy;
import com.sentinel.audit.pack.RulePack;
import com.sentinel.audit.pack.ToolSpec;
import jakarta.enterprise.context.ApplicationScoped;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.PathMatcher;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Importa findings de <b>qualquer ferramenta que exporte SARIF 2.1.0</b> (SpotBugs, Checkstyle, CodeQL, Sonar,
 * dependency-cruiser...) a partir das fontes declaradas nos pacotes ({@code tools/*.yml}), sem código Java novo.
 * <p>
 * Dois modos, com riscos diferentes:
 * <ul>
 *   <li>{@code input}: lê arquivos SARIF já presentes no projeto auditado (ex.: gerados pelo CI do time).
 *       Só leitura; sempre permitido.</li>
 *   <li>{@code command}: executa a ferramenta. Pacote é código de confiança, então isso só roda se o administrador
 *       ligou {@code sentinel.audit.packs.allow-tools}; o comando é executado sem shell, com o projeto como diretório de trabalho.</li>
 * </ul>
 */
@ApplicationScoped
public class SarifAnalyzer implements CodeAnalyzer {

    private static final long BYTES_PER_MB = 1024L * 1024;
    private static final String ELLIPSIS = "...";
    private static final int TITLE_MAX_CHARS = 500;
    /** Coluna {@code Finding.description}: a evidência do codeFlow só entra no que sobra dela. */
    private static final int DESCRIPTION_MAX_CHARS = 2000;
    private static final int FLOW_MAX_STEPS = 10;
    private static final String FLOW_HEADER = "\nCaminho do dado:";
    /** Prefixo {@code **}{@code /} de um glob, que também casa na raiz. */
    private static final String ANY_DIR_PREFIX = "**/";
    /** Faixas de severidade da nota CVSS (FIRST): crítico a partir de 9,0, alto de 7,0 e médio de 4,0. */
    private static final double CVSS_CRITICAL_FROM = 9.0;
    private static final double CVSS_HIGH_FROM = 7.0;
    private static final double CVSS_MEDIUM_FROM = 4.0;
    /** "CWE-89", "CWE-400: texto" e "external/cwe/cwe-089" (CodeQL): o número vem depois de "cwe" e não de outra palavra. */
    private static final Pattern CWE_NUMBER = Pattern.compile("(?<![a-z0-9])cwe[-_ ]?(\\d{1,7})(?!\\d)", Pattern.CASE_INSENSITIVE);
    /** Taxa do SARIF cujo id é só o número ("89"): vale quando o componente da taxonomia se chama CWE. */
    private static final Pattern DIGITS_ONLY = Pattern.compile("\\d{1,7}");


    private static final Logger LOG = Logger.getLogger(SarifAnalyzer.class);
    private static final String ANALYZER_NAME = "SARIF";
    private static final ObjectMapper MAPPER = JsonMappers.padrao();
    private static final long MAX_SARIF_BYTES = 20L * 1024 * 1024;
    private static final int MAX_FINDINGS_PER_TOOL = 1000;
    private static final int MAX_INPUT_FILES = 50;

    @ConfigProperty(name = "sentinel.audit.packs.allow-tools", defaultValue = "false")
    boolean allowTools = false;

    /** Substituível em testes. */
    String pathEnv = System.getenv("PATH");

    @Override
    public AnalyzerResult analyze(Path projectPath, AuditRun auditRun) {
        return analyze(projectPath, auditRun, null);
    }

    /** O que uma análise acumula: o projeto, a auditoria, os achados e o resumo das ferramentas de comando. */
    private record Coleta(Path projectPath, AuditRun auditRun, List<Finding> findings, SarifResumo resumo) {
    }

    @Override
    public AnalyzerResult analyze(Path projectPath, AuditRun auditRun, AuditPolicy policy) {
        Instant start = Instant.now();
        Coleta coleta = new Coleta(projectPath, auditRun, new ArrayList<>(), new SarifResumo());
        if (policy != null) {
            for (RulePack pack : policy.packs()) {
                if (!analisarPacote(pack, policy, coleta)) {
                    break;
                }
            }
            if (!policy.packs().isEmpty() && policy.packs().stream().noneMatch(p -> SarifResumo.TOOLS_PACK_ID.equals(p.id()))) {
                coleta.resumo().joernDesligado();
            }
        }
        return new AnalyzerResult(coleta.findings(), ANALYZER_NAME, Duration.between(start, Instant.now()), null,
                coleta.resumo().texto());
    }

    /** Roda as fontes SARIF de um pacote. Devolve {@code false} quando a thread foi interrompida e a análise deve parar. */
    private boolean analisarPacote(RulePack pack, AuditPolicy policy, Coleta coleta) {
        boolean trusted = policy.isToolPackTrusted(pack.id());
        for (ToolSpec spec : pack.tools()) {
            String desligada = policy.toolOffNote(spec);
            if (desligada != null) {
                coleta.resumo().ladoDesligado(spec, desligada);
                continue;
            }
            try {
                analisarFonte(spec, trusted, coleta);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            } catch (Exception e) {
                LOG.warnf("Fonte SARIF '%s' falhou e foi ignorada: %s", spec.id(), e.getMessage());
                coleta.resumo().falhou(spec);
            }
        }
        return true;
    }

    private void analisarFonte(ToolSpec spec, boolean trusted, Coleta coleta) throws Exception {
        if (spec.executes()) {
            SarifExecucao e = executar(spec, coleta.projectPath(), coleta.auditRun(), trusted);
            coleta.findings().addAll(e.findings());
            coleta.resumo().registrar(spec, e);
        } else {
            coleta.findings().addAll(readInputs(spec, coleta.projectPath(), coleta.auditRun()));
        }
    }

    // ------------------------------------------------------------------ modo input

    List<Finding> readInputs(ToolSpec spec, Path projectPath, AuditRun run) throws IOException {
        PathMatcher matcher = FileSystems.getDefault().getPathMatcher("glob:" + spec.input());
        List<Finding> out = new ArrayList<>();
        try (Stream<Path> walk = Files.walk(projectPath)) {
            List<Path> files = walk.filter(p -> Files.isRegularFile(p) && !Files.isSymbolicLink(p)
                    && !ExternalTools.inIgnoredDir(projectPath.relativize(p).toString())
                    && matcher.matches(projectPath.relativize(p))).limit(MAX_INPUT_FILES).toList();
            for (Path f : files) {
                if (Files.size(f) > MAX_SARIF_BYTES) {
                    LOG.warnf("SARIF %s ignorado: maior que %d MB", f.getFileName(), MAX_SARIF_BYTES / BYTES_PER_MB);
                    continue;
                }
                out.addAll(parse(Files.readString(f, StandardCharsets.UTF_8), spec, projectPath, run));
            }
        }
        return out;
    }

    // ------------------------------------------------------------------ modo command

    List<Finding> runCommand(ToolSpec spec, Path projectPath, AuditRun run) throws IOException, InterruptedException {
        return runCommand(spec, projectPath, run, false);
    }

    List<Finding> runCommand(ToolSpec spec, Path projectPath, AuditRun run, boolean trustedPack)
            throws IOException, InterruptedException {
        return executar(spec, projectPath, run, trustedPack).findings();
    }

    SarifExecucao executar(ToolSpec spec, Path projectPath, AuditRun run, boolean trustedPack)
            throws IOException, InterruptedException {
        if (!allowTools && !trustedPack) {
            LOG.infof("Fonte SARIF '%s' executa um comando e foi ignorada: ative sentinel.audit.packs.allow-tools para permitir", spec.id());
            return SarifExecucao.semAchados(SarifExecucao.Situacao.SEM_PERMISSAO);
        }
        Path exe = resolveExecutable(spec.command().get(0));
        if (exe == null) {
            LOG.infof("Fonte SARIF '%s': executável '%s' não encontrado; ignorada", spec.id(), spec.command().get(0));
            return SarifExecucao.semAchados(SarifExecucao.Situacao.NAO_INSTALADA);
        }
        Optional<List<String>> files = inputFiles(spec, projectPath);
        if (files.isEmpty()) {
            LOG.debugf("Fonte SARIF '%s': nenhum arquivo do tipo esperado no projeto; ignorada", spec.id());
            return SarifExecucao.semAchados(SarifExecucao.Situacao.SEM_ARQUIVOS);
        }
        Path output = Files.createTempFile("sarif-", ".json");
        Instant inicio = Instant.now();
        try {
            List<String> cmd = buildCommand(exe, spec, files.get(), projectPath, output);
            int code = ExternalTools.run(cmd, projectPath, Map.of(), spec.timeoutSeconds(), spec.stdout() ? output : null);
            String sarif = readUsableOutput(spec, output, code);
            long segundos = Duration.between(inicio, Instant.now()).toSeconds();
            if (sarif == null) {
                return new SarifExecucao(List.of(), SarifExecucao.Situacao.SEM_RESULTADO, segundos);
            }
            List<Finding> achados = parse(sarif, spec, projectPath, run);
            LOG.infof("Fonte SARIF '%s' rodou em %d s: %d achado(s)", spec.id(), segundos, achados.size());
            return new SarifExecucao(achados, SarifExecucao.Situacao.RODOU, segundos);
        } finally {
            Files.deleteIfExists(output);
        }
    }

    /** Arquivos que a ferramenta recebe em {@code {files}}; vazio (Optional) se a fonte exige certos tipos e não há nenhum. */
    private static Optional<List<String>> inputFiles(ToolSpec spec, Path projectPath) throws IOException {
        if (spec.appliesTo().isEmpty()) {
            return Optional.of(List.of());
        }
        List<String> files = matchingFiles(projectPath, spec.appliesTo());
        return files.isEmpty() ? Optional.empty() : Optional.of(files);
    }

    private static List<String> buildCommand(Path exe, ToolSpec spec, List<String> files, Path projectPath, Path output) {
        List<String> cmd = new ArrayList<>();
        cmd.add(exe.toString());
        for (String arg : spec.command().subList(1, spec.command().size())) {
            if (arg.equals("{files}")) {
                cmd.addAll(files);
            } else {
                cmd.add(arg.replace("{project}", projectPath.toString()).replace("{output}", output.toString()));
            }
        }
        return cmd;
    }

    /** O SARIF gerado, ou nulo (com aviso no log) se a ferramenta estourou o tempo, não gerou nada ou gerou demais. */
    private static String readUsableOutput(ToolSpec spec, Path output, int code) throws IOException {
        if (code == -1) {
            LOG.warnf("Fonte SARIF '%s' excedeu %ds e foi encerrada", spec.id(), spec.timeoutSeconds());
            return null;
        }
        long size = Files.size(output);
        if (size == 0) {
            LOG.warnf("Fonte SARIF '%s' terminou (código %d) sem gerar o arquivo SARIF", spec.id(), code);
            return null;
        }
        if (size > MAX_SARIF_BYTES) {
            LOG.warnf("SARIF de '%s' ignorado: maior que %d MB", spec.id(), MAX_SARIF_BYTES / BYTES_PER_MB);
            return null;
        }
        return Files.readString(output, StandardCharsets.UTF_8);
    }

    static final int MAX_MATCHED_FILES = 500;

    /** Arquivos do projeto (caminho relativo) que casam com algum glob; ignora pastas de build e links simbólicos. */
    static List<String> matchingFiles(Path projectPath, List<String> globs) throws IOException {
        List<PathMatcher> matchers = new ArrayList<>();
        for (String g : globs) {
            // no glob do Java "/**/" exige ao menos uma pasta; gera também a variante com zero pastas
            java.util.Set<String> variants = new java.util.LinkedHashSet<>();
            variants.add(g);
            variants.add(g.replace("/**/", "/"));
            if (g.startsWith(ANY_DIR_PREFIX)) {
                variants.add(g.substring(ANY_DIR_PREFIX.length()));
                variants.add(g.substring(ANY_DIR_PREFIX.length()).replace("/**/", "/"));
            }
            for (String v : variants) {
                matchers.add(FileSystems.getDefault().getPathMatcher("glob:" + v));
            }
        }
        try (Stream<Path> walk = Files.walk(projectPath)) {
            return walk.filter(p -> Files.isRegularFile(p) && !Files.isSymbolicLink(p))
                    .map(projectPath::relativize)
                    .filter(rel -> !ExternalTools.inIgnoredDir(rel.toString()))
                    .filter(rel -> !VendoredCode.hasThirdPartyBanner(projectPath.resolve(rel)))
                    .filter(rel -> !rel.toString().startsWith("-"))          // nome de arquivo não pode virar opção da ferramenta
                    .filter(rel -> matchers.stream().anyMatch(m -> m.matches(rel)))
                    .map(rel -> rel.toString().replace('\\', '/'))
                    .sorted().limit(MAX_MATCHED_FILES).toList();
        }
    }

    private Path resolveExecutable(String name) {
        if (name.contains("/") || name.contains("\\")) {
            Path p = Path.of(name);
            return Files.isRegularFile(p) && Files.isExecutable(p) ? p : null;
        }
        return ExternalTools.find(name, pathEnv);
    }

    // ------------------------------------------------------------------ leitura do SARIF

    List<Finding> parse(String sarif, ToolSpec spec, Path projectPath, AuditRun run) {
        List<Finding> out = new ArrayList<>();
        if (sarif == null || sarif.isBlank()) {
            return out;
        }
        try {
            JsonNode runs = MAPPER.readTree(sarif).path("runs");
            for (JsonNode r : runs) {
                if (!collectRun(r, spec, projectPath, run, out)) {
                    return out;
                }
            }
        } catch (Exception e) {
            LOG.warnf("Não foi possível interpretar o SARIF de '%s': %s", spec.id(), e.getMessage());
            return new ArrayList<>();
        }
        return out;
    }

    /** Lê os resultados de uma execução do SARIF; devolve falso quando o limite por ferramenta foi atingido. */
    private boolean collectRun(JsonNode r, ToolSpec spec, Path projectPath, AuditRun run, List<Finding> out) {
        Map<String, JsonNode> rules = new HashMap<>();
        for (JsonNode rule : r.path("tool").path("driver").path("rules")) {
            rules.put(rule.path("id").asString(""), rule);
        }
        for (JsonNode result : r.path("results")) {
            if (out.size() >= MAX_FINDINGS_PER_TOOL) {
                LOG.warnf("SARIF de '%s': mais de %d resultados, o restante foi ignorado", spec.id(), MAX_FINDINGS_PER_TOOL);
                return false;
            }
            if (!isFailure(result) || isSuppressed(result)) {
                continue;                                  // não é defeito ou já suprimido na própria ferramenta
            }
            Finding f = toFinding(result, rules, spec, projectPath, run);
            if (f != null && !qualityInIgnoredPath(f, projectPath)) {
                out.add(f);
            }
        }
        return true;
    }

    /**
     * Só é defeito o resultado que a spec SARIF 2.1.0 trata como falha: {@code kind} "fail" (ou ausente, o padrão da
     * spec, seção 3.27.9) e {@code baselineState} diferente de "absent" (achado já corrigido, seção 3.27.24).
     * Resultados "pass", "notApplicable", "informational", "open" e "review" não são falha.
     */
    private static boolean isFailure(JsonNode result) {
        String kind = result.path("kind").asString("fail");
        return "fail".equals(kind) && !"absent".equals(result.path("baselineState").asString(""));
    }

    /**
     * Supressão só vale quando aceita: {@code status} "accepted" ou ausente (padrão da spec, seção 3.35).
     * "rejected" e "underReview" não suprimem; basta uma supressão válida.
     */
    private static boolean isSuppressed(JsonNode result) {
        JsonNode suppressions = result.path("suppressions");
        if (!suppressions.isArray()) {
            return false;
        }
        for (JsonNode s : suppressions) {
            String status = s.path("status").asString("accepted");
            if ("accepted".equals(status)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Achado de qualidade (não de segurança) em pasta ignorada, como testes, ou em biblioteca de terceiros embutida
     * (nome conhecido ou cabeçalho de licença externa): a ferramenta leu o projeto inteiro, o Sentinel não quer isso.
     */
    private static boolean qualityInIgnoredPath(Finding f, Path projectPath) {
        return f.getCategory() != Category.SECURITY
                && (ExternalTools.inIgnoredDir(f.getFilePath()) || PathRole.of(f.getFilePath()) == PathRole.TEST
                || isThirdPartyFile(f.getFilePath(), projectPath));
    }

    private static boolean isThirdPartyFile(String rel, Path projectPath) {
        if (rel == null || rel.isBlank() || projectPath == null) {
            return false;
        }
        try {
            return VendoredCode.hasThirdPartyBanner(projectPath.resolve(rel));
        } catch (RuntimeException e) {
            return false;                                  // caminho que não é de arquivo (ex.: "." do projeto)
        }
    }

    private Finding toFinding(JsonNode result, Map<String, JsonNode> rules, ToolSpec spec, Path projectPath, AuditRun run) {
        String ruleId = result.path("ruleId").asString(result.path("rule").path("id").asString(""));
        if (ruleId.isBlank()) {
            return null;
        }
        JsonNode rule = rules.get(ruleId);
        String message = result.path("message").path("text").asString(ruleId);
        JsonNode phys = result.path("locations").path(0).path("physicalLocation");

        Finding f = new Finding();
        f.setAuditRun(run);
        f.setToolSource(spec.name());
        f.setCategory(spec.category());
        f.setSeverity(severity(result, rule, spec));
        f.setRuleId(spec.id() + "-" + ruleId);
        f.setFilePath(relativeUri(projectPath, phys.path("artifactLocation").path("uri").asString("")));
        f.setLineNumber(phys.path("region").path("startLine").asInt(0));
        String title = message.lines().findFirst().orElse(ruleId);
        f.setTitle(title.length() > TITLE_MAX_CHARS ? title.substring(0, TITLE_MAX_CHARS - ELLIPSIS.length()) + ELLIPSIS : title);
        String help = rule == null ? "" : rule.path("helpUri").asString("");
        String base = message + (help.isBlank() ? "" : " Detalhes: " + help);
        f.setDescription(withFlow(base, result, projectPath));
        String snippet = phys.path("region").path("snippet").path("text").asString("");
        if (!snippet.isBlank()) {
            f.setCodeSnippet(SemgrepMapper.limitar(snippet));
        }
        f.setCveId(cweOf(result, rule));
        return f;
    }

    /**
     * Acrescenta à descrição os passos de {@code codeFlows[0].threadFlows[0].locations} (SARIF 2.1.0, seção 3.36), um por linha
     * em {@code arquivo:linha  código} (o texto do passo é o código, em {@code location.message} ou ao lado de {@code location}), no máximo {@value #FLOW_MAX_STEPS}. A mensagem original nunca é cortada pela evidência:
     * passo que não cabe nos {@value #DESCRIPTION_MAX_CHARS} caracteres da coluna não entra (o último que cabe pode ser abreviado).
     */
    static String withFlow(String base, JsonNode result, Path projectPath) {
        String head = base.length() > DESCRIPTION_MAX_CHARS ? base.substring(0, DESCRIPTION_MAX_CHARS - ELLIPSIS.length()) + ELLIPSIS : base;
        StringBuilder out = new StringBuilder(head);
        boolean header = false;
        int steps = 0;
        for (JsonNode step : result.path("codeFlows").path(0).path("threadFlows").path(0).path("locations")) {
            if (steps >= FLOW_MAX_STEPS) {
                break;
            }
            JsonNode loc = step.path("location");
            JsonNode phys = loc.path("physicalLocation");
            String file = relativeUri(projectPath, phys.path("artifactLocation").path("uri").asString(""));
            if (file.isBlank()) {
                continue;
            }
            int line = phys.path("region").path("startLine").asInt(0);
            // a spec põe o texto em location.message; o Joern real o põe ao lado de location, no próprio passo
            String text = loc.path("message").path("text").asString(step.path("message").path("text").asString(""));
            String code = text.strip().replaceAll("\\s+", " ");
            String entry = "\n" + (steps + 1) + ". " + file + (line > 0 ? ":" + line : "") + (code.isEmpty() ? "" : "  " + code);
            int need = entry.length() + (header ? 0 : FLOW_HEADER.length());
            if (out.length() + need > DESCRIPTION_MAX_CHARS) {
                int room = DESCRIPTION_MAX_CHARS - out.length() - (header ? 0 : FLOW_HEADER.length()) - ELLIPSIS.length();
                if (room > file.length() + 8) {                  // cabe ao menos "n. arquivo:linha" e um pedaço do código
                    appendHeader(out, header);
                    out.append(entry, 0, room).append(ELLIPSIS);
                }
                break;
            }
            header = appendHeader(out, header);
            out.append(entry);
            steps++;
        }
        return out.toString();
    }

    private static boolean appendHeader(StringBuilder out, boolean done) {
        if (!done) {
            out.append(FLOW_HEADER);
        }
        return true;
    }

    /**
     * CWE do achado, no formato {@code CWE-NN} sem zeros à esquerda, ou {@code null} se a ferramenta não disse.
     * Ordem: {@code result.taxa} (o mais específico), {@code rule.relationships[].target} e {@code rule.properties.tags}
     * (SARIF 2.1.0, seção 3.19; tags são a convenção de CodeQL, Joern e Semgrep). A primeira que trouxer um CWE vale.
     * Não reaproveita {@code SemgrepMapper.extractCwe}: aquele lê um só campo do Semgrep e não normaliza zeros.
     */
    static String cweOf(JsonNode result, JsonNode rule) {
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

    /** Severidade: mapa do pacote por nível > {@code security-severity} (convenção do GitHub) > padrão por nível. */
    static Severity severity(JsonNode result, JsonNode rule, ToolSpec spec) {
        String level = result.path("level").asString(rule == null ? "warning"
                : rule.path("defaultConfiguration").path("level").asString("warning")).toLowerCase(java.util.Locale.ROOT);
        Severity mapped = spec.levelSeverity().get(level);
        if (mapped != null) {
            return mapped;
        }
        Severity byScore = fromSecurityScore(result, rule);
        if (byScore != null) {
            return byScore;
        }
        return switch (level) {
            case "error" -> Severity.HIGH;
            case "warning" -> Severity.MEDIUM;
            case "note" -> Severity.LOW;
            default -> Severity.INFO;
        };
    }

    /** Severidade pela nota {@code security-severity} (0-10), no resultado ou na regra; nulo se não houver nota útil. */
    private static Severity fromSecurityScore(JsonNode result, JsonNode rule) {
        JsonNode sec = result.path("properties").path("security-severity");
        if (sec.isMissingNode() && rule != null) {
            sec = rule.path("properties").path("security-severity");
        }
        if (sec.isMissingNode()) {
            return null;
        }
        double score = sec.isNumber() ? sec.asDouble(0.0) : parseDouble(sec.asString(""));
        if (score >= CVSS_CRITICAL_FROM) {
            return Severity.CRITICAL;
        }
        if (score >= CVSS_HIGH_FROM) {
            return Severity.HIGH;
        }
        if (score >= CVSS_MEDIUM_FROM) {
            return Severity.MEDIUM;
        }
        return score > 0.0 ? Severity.LOW : null;
    }

    private static double parseDouble(String s) {
        try {
            return Double.parseDouble(s);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static String relativeUri(Path root, String uri) {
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
        return ExternalTools.relativize(root, path);
    }

    @Override
    public String getName() {
        return ANALYZER_NAME;
    }

    @Override
    public boolean supports(Stack stack) {
        return true;
    }
}
