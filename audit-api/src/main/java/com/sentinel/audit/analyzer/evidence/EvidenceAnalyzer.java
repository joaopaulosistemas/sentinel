package com.sentinel.audit.analyzer.evidence;

import com.sentinel.audit.analyzer.AnalyzerResult;
import com.sentinel.audit.analyzer.CodeAnalyzer;
import com.sentinel.audit.model.AuditRun;
import com.sentinel.audit.model.Finding;
import com.sentinel.audit.model.Stack;
import jakarta.enterprise.context.ApplicationScoped;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

/**
 * Analisa evidências geradas fora do Sentinel, sem tocar em banco nem aplicação em produção: o dump do esquema, as
 * estatísticas e os planos do Postgres, a cobertura de testes e o histograma de memória da JVM.
 * <p>
 * Os arquivos ficam em {@code .sentinel/evidence/} dentro do projeto auditado (o Sentinel copia para lá a pasta do
 * sistema em {@code SENTINEL_EVIDENCE_DIR}; veja {@code EvidenceStager}). O formato é reconhecido pelo conteúdo e
 * pelo nome, e o que não for reconhecido é ignorado.
 */
@ApplicationScoped
public class EvidenceAnalyzer implements CodeAnalyzer {

    private static final double DEFAULT_MIN_LINE_COVERAGE = 60;
    private static final long BYTES_PER_MB = 1024L * 1024;
    private static final int PACKAGE_SCAN_DEPTH = 12;
    private static final int PACKAGE_SCAN_MAX_FILES = 5000;
    /** Quantas linhas do início de cada arquivo .java são lidas para achar o {@code package}. */
    private static final int PACKAGE_SCAN_HEAD_LINES = 40;
    /** Pacote raiz da aplicação: os três primeiros segmentos (br.com.empresa). */
    private static final int ROOT_PACKAGE_SEGMENTS = 3;


    private static final Logger LOG = Logger.getLogger(EvidenceAnalyzer.class);
    public static final String NAME = "Evidências";
    public static final String DIR = ".sentinel/evidence";
    static final long MAX_FILE_BYTES = 200L * 1024 * 1024;
    private static final Pattern PACKAGE = Pattern.compile("^\\s*package\\s+([\\w.]+)\\s*;", Pattern.MULTILINE);

    @ConfigProperty(name = "sentinel.audit.evidence.min-line-coverage", defaultValue = "60")
    double minLineCoverage = DEFAULT_MIN_LINE_COVERAGE;

    /** Há algo para analisar em {@code .sentinel/evidence}? Sem evidências o analisador nem entra na auditoria. */
    public boolean hasEvidence(Path projectPath) {
        Path dir = projectPath.resolve(DIR);
        if (!Files.isDirectory(dir)) {
            return false;
        }
        try (Stream<Path> files = Files.list(dir)) {
            return files.anyMatch(Files::isRegularFile);
        } catch (IOException e) {
            return false;
        }
    }

    @Override
    public AnalyzerResult analyze(Path projectPath, AuditRun auditRun) {
        Instant start = Instant.now();
        List<Finding> findings = new ArrayList<>();
        Path dir = projectPath.resolve(DIR);
        if (!Files.isDirectory(dir)) {
            return new AnalyzerResult(findings, NAME, Duration.between(start, Instant.now()));
        }
        LazyPackages packages = new LazyPackages(projectPath);
        List<String> read = new ArrayList<>();
        List<String> skipped = new ArrayList<>();
        try (Stream<Path> files = Files.list(dir)) {
            for (Path file : files.filter(Files::isRegularFile).sorted().toList()) {
                String rel = DIR + "/" + file.getFileName();
                String fileName = file.getFileName().toString();
                try {
                    String why = skipReason(file, fileName);
                    if (why != null) {
                        skipped.add(fileName + " (" + why + ")");
                        continue;
                    }
                    findings.addAll(checkEvidence(file, rel, auditRun, packages));
                    read.add(fileName);
                } catch (IOException | RuntimeException e) {
                    LOG.warnf("Não foi possível analisar a evidência %s: %s", rel, e.getMessage());
                    skipped.add(fileName + " (não foi possível ler)");
                }
            }
        } catch (IOException e) {
            LOG.warnf("Não foi possível listar %s: %s", DIR, e.getMessage());
        }
        LOG.infof("Evidências: %d findings", findings.size());
        return new AnalyzerResult(findings, NAME, Duration.between(start, Instant.now()), null, usageNote(read, skipped));
    }

    /** Por que o arquivo nem é lido; nulo se ele deve ser analisado. */
    private static String skipReason(Path file, String fileName) throws IOException {
        if (Files.size(file) > MAX_FILE_BYTES) {
            return "maior que " + MAX_FILE_BYTES / BYTES_PER_MB + " MB";
        }
        return EvidenceKind.of(fileName.toLowerCase(Locale.ROOT)) == EvidenceKind.OTHER ? "tipo não reconhecido" : null;
    }

    /** Resumo mostrado na tela da auditoria: o que foi lido e o que ficou de fora, para a pessoa saber o que valeu. */
    private static String usageNote(List<String> read, List<String> skipped) {
        StringBuilder sb = new StringBuilder();
        if (!read.isEmpty()) {
            sb.append("leu ").append(read.size()).append(": ").append(String.join(", ", read));
        }
        if (!skipped.isEmpty()) {
            sb.append(sb.length() > 0 ? "; " : "").append("ignorou ").append(skipped.size()).append(": ")
                    .append(String.join(", ", skipped));
        }
        return sb.length() == 0 ? null : sb.toString();
    }

    /** Escolhe a verificação pelo tipo do arquivo de evidência (SQL, CSV, plano JSON, cobertura, histograma de heap). */
    private List<Finding> checkEvidence(Path file, String rel, AuditRun auditRun, LazyPackages packages) throws IOException {
        if (Files.size(file) > MAX_FILE_BYTES) {
            LOG.warnf("Evidência %s ignorada: maior que %d MB", rel, MAX_FILE_BYTES / BYTES_PER_MB);
            return List.of();
        }
        String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
        String text = Files.readString(file, StandardCharsets.UTF_8);
        return switch (EvidenceKind.of(name)) {
            case SQL -> SchemaChecks.run(text, rel, auditRun);
            case CSV -> csv(text, rel, auditRun);
            // parse/parseJacocoXml lançam com conteúdo inválido: o catch de analyze() registra o arquivo como ignorado
            case PLAN -> PlanChecks.run(PlanChecks.parse(text), rel, auditRun);
            case JACOCO -> CoverageChecks.run(CoverageChecks.parseJacocoXml(text), rel, minLineCoverage, auditRun);
            case LCOV -> CoverageChecks.run(CoverageChecks.lcov(text), rel, minLineCoverage, auditRun);
            case HEAP -> HeapChecks.run(HeapChecks.parse(text), packages.get(), rel, auditRun);
            case OTHER -> List.of();
        };
    }

    /** Tipo de evidência pelo nome do arquivo (em minúsculas); a primeira que combina vale. */
    private enum EvidenceKind {
        SQL(n -> n.endsWith(".sql")),
        CSV(n -> n.endsWith(".csv")),
        PLAN(n -> n.endsWith(".json")),
        JACOCO(n -> n.endsWith(".xml")),
        LCOV(n -> n.endsWith(".info") || n.startsWith("lcov")),
        HEAP(n -> n.endsWith(".txt") || n.endsWith(".histo")),
        OTHER(n -> true);

        private final java.util.function.Predicate<String> matches;

        EvidenceKind(java.util.function.Predicate<String> matches) {
            this.matches = matches;
        }

        static EvidenceKind of(String name) {
            return java.util.Arrays.stream(values()).filter(k -> k.matches.test(name)).findFirst().orElse(OTHER);
        }
    }

    /** Os pacotes da aplicação só são levantados (varrendo o projeto) se algum histograma de heap aparecer. */
    private static final class LazyPackages {
        private final Path projectPath;
        private Set<String> value;

        LazyPackages(Path projectPath) {
            this.projectPath = projectPath;
        }

        Set<String> get() {
            if (value == null) {
                value = applicationPackages(projectPath);
            }
            return value;
        }
    }

    private List<Finding> csv(String text, String rel, AuditRun run) {
        List<Csv.Row> rows = Csv.parse(text);
        if (!rows.isEmpty() && rows.get(0).has("line_missed")) {
            return CoverageChecks.run(CoverageChecks.jacocoCsv(rows), rel, minLineCoverage, run);
        }
        return switch (PgStatChecks.detect(rows)) {
            case STATEMENTS -> PgStatChecks.statements(rows, rel, run);
            case TABLES -> PgStatChecks.tables(rows, rel, run);
            case INDEXES -> PgStatChecks.indexes(rows, rel, run);
            case UNKNOWN -> List.of();
        };
    }

    /** Pacotes raiz das classes do projeto (três primeiros níveis do {@code package}), para separar código próprio de biblioteca. */
    static Set<String> applicationPackages(Path projectPath) {
        Set<String> roots = new LinkedHashSet<>();
        try (Stream<Path> files = Files.walk(projectPath, PACKAGE_SCAN_DEPTH)) {
            files.filter(p -> p.toString().endsWith(".java") && !p.toString().contains("/node_modules/")
                            && !p.toString().contains("/.sentinel/"))
                    .limit(PACKAGE_SCAN_MAX_FILES).forEach(p -> {
                        try (Stream<String> lines = Files.lines(p, StandardCharsets.UTF_8)) {
                            lines.limit(PACKAGE_SCAN_HEAD_LINES).map(PACKAGE::matcher).filter(Matcher::find).findFirst().ifPresent(m -> {
                                String[] parts = m.group(1).split("\\.");
                                // br.com.empresa.app -> "br.com.empresa"; com.empresa.app -> "com.empresa.app"
                                int n = Math.min(parts.length, ROOT_PACKAGE_SEGMENTS);
                                roots.add(String.join(".", java.util.Arrays.copyOf(parts, n)));
                            });
                        } catch (IOException | RuntimeException ignored) {
                            // arquivo ilegível: segue
                        }
                    });
        } catch (IOException | RuntimeException ignored) {
            // sem pacotes conhecidos: só o histograma geral é gerado
        }
        return roots;
    }

    @Override
    public String getName() {
        return NAME;
    }

    @Override
    public boolean supports(Stack stack) {
        return true;
    }
}
