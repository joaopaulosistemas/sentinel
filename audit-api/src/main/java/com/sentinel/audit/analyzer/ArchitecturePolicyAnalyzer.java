package com.sentinel.audit.analyzer;

import com.sentinel.audit.model.AuditRun;
import com.sentinel.audit.model.Category;
import com.sentinel.audit.model.Finding;
import com.sentinel.audit.model.Severity;
import com.sentinel.audit.model.Stack;
import com.sentinel.audit.pack.ArchitecturePolicy;
import com.sentinel.audit.pack.ArchitecturePolicy.Convention;
import com.sentinel.audit.pack.ArchitecturePolicy.Layer;
import com.sentinel.audit.pack.ArchitecturePolicy.LayerRule;
import com.sentinel.audit.pack.AuditPolicy;
import jakarta.enterprise.context.ApplicationScoped;
import org.jboss.logging.Logger;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.PathMatcher;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Aplica a política declarativa dos pacotes ({@code architecture.yml}) ao projeto auditado:
 * dependências proibidas entre camadas (imports Java/TypeScript), convenções por arquivo (regex exigida/proibida),
 * arquivos obrigatórios e política de bibliotecas (proibidas, versão mínima, obrigatórias, só aprovadas).
 * Não executa nada do projeto: só lê arquivos.
 */
@ApplicationScoped
public class ArchitecturePolicyAnalyzer implements CodeAnalyzer {

    private static final String ELLIPSIS = "...";
    private static final int TITLE_MAX_CHARS = 500;
    /** Quantas vezes o {@code /**}{@code /} de um glob pode ser expandido (uma ou mais pastas / nenhuma). */
    private static final int MAX_GLOB_EXPANSION_DEPTH = 3;
    private static final String ANY_DIRS = "/**/";


    private static final Logger LOG = Logger.getLogger(ArchitecturePolicyAnalyzer.class);
    private static final String ANALYZER_NAME = "Arquitetura (pacotes)";
    private static final long MAX_FILE_BYTES = 1_000_000;
    private static final int MAX_FILES = 20_000;
    private static final int MAX_FINDINGS = 500;

    /** Grupo 1: {@code static} (se houver); grupo 2: nome importado; grupo 3: {@code .*} do import curinga (se houver). */
    private static final Pattern JAVA_IMPORT = Pattern.compile("^\\s*import\\s+(static\\s+)?([\\w.]+?)(\\.\\*)?\\s*;");
    /** Membro fictício do pacote de um import curinga: {@code app.repository.*} é julgado como {@code app.repository.X}. */
    private static final String WILDCARD_MEMBER = ".X";
    private static final Pattern TS_IMPORT = Pattern.compile(
            "(?:\\b(?:import|export)\\s+(?:type\\s+)?(?:[^'\"\\n;]*?\\s+from\\s+)?|\\brequire\\(\\s*|\\bimport\\(\\s*)['\"]([^'\"\\n]+)['\"]");
    private static final Pattern PACKAGE_DECL = Pattern.compile("^\\s*package\\s+([\\w.]+)\\s*;", Pattern.MULTILINE);
    private static final String[] TS_SUFFIXES = {"", ".ts", ".tsx", ".js", ".jsx", ".mjs", "/index.ts", "/index.tsx", "/index.js"};

    @Override
    public AnalyzerResult analyze(Path projectPath, AuditRun auditRun) {
        return analyze(projectPath, auditRun, null);
    }

    @Override
    public AnalyzerResult analyze(Path projectPath, AuditRun auditRun, AuditPolicy policy) {
        Instant start = Instant.now();
        List<Finding> findings = new ArrayList<>();
        ArchitecturePolicy arch = policy == null ? ArchitecturePolicy.EMPTY : policy.architecture();
        if (!arch.isEmpty()) {
            try {
                findings = check(projectPath, auditRun, arch);
            } catch (Exception e) {
                LOG.warnf("Política de arquitetura não pôde ser aplicada: %s", e.getMessage());
            }
        }
        return new AnalyzerResult(findings, ANALYZER_NAME, Duration.between(start, Instant.now()));
    }

    @Override
    public boolean supports(Stack stack) {
        return true;
    }

    @Override
    public String getName() {
        return ANALYZER_NAME;
    }

    // ------------------------------------------------------------------ orquestração

    List<Finding> check(Path root, AuditRun run, ArchitecturePolicy pol) throws IOException {
        List<Finding> out = new ArrayList<>();
        Compiled c = new Compiled(pol);
        List<Path> files = collect(root);
        Set<String> relPaths = new java.util.HashSet<>();
        for (Path f : files) {
            relPaths.add(rel(root, f));
        }
        boolean needContent = !pol.layers().isEmpty() || !pol.conventions().isEmpty() || !pol.modules().isEmpty();
        ModuleChecks modules = new ModuleChecks(pol.modules());
        if (layersConfigured(c)) {
            c.projectRoots = ProjectRoots.withoutLayerFolders(ProjectRoots.of(root, files), asPath -> inAnyLayerPath(c, asPath));
            c.tsScopes = ProjectRoots.tsScopesOf(files);
        }
        if (needContent) {
            for (Path f : files) {
                if (out.size() >= MAX_FINDINGS) {
                    break;
                }
                String rel = rel(root, f);
                String content;
                try {
                    content = Files.readString(f, StandardCharsets.UTF_8);
                } catch (IOException | RuntimeException e) {
                    continue;                                  // binário ou codificação inválida
                }
                checkLayers(rel, content, c, run, out);
                checkConventions(rel, content, c, run, out);
                modules.read(rel, content);
            }
            modules.report(run, out);
        }
        ArchRequiredFiles.check(root, relPaths, pol, run, out);
        ComponentPolicyChecks.check(root, pol, run, out);
        return out.size() > MAX_FINDINGS ? new ArrayList<>(out.subList(0, MAX_FINDINGS)) : out;
    }

    // ------------------------------------------------------------------ camadas

    private void checkLayers(String rel, String content, Compiled c, AuditRun run, List<Finding> out) {
        boolean java = rel.endsWith(".java");
        if (!layersApply(rel, java, c)) {
            return;
        }
        String own = layerOfFile(rel, java ? declaredPackage(content) : null, c);
        if (own == null) {
            return;
        }
        String[] lines = content.split("\n", -1);
        for (int i = 0; i < lines.length; i++) {
            String stripped = lines[i].strip();
            if (isCommentLine(stripped)) {
                continue;
            }
            for (String to : importTargets(lines[i], java, rel, c)) {
                if (to != null && !to.equals(own)) {
                    judge(new Edge(own, to), new ArchPlace(rel, i + 1, stripped), c, run, out);
                }
            }
        }
    }

    /** Só Java e TS/JS têm imports que as camadas conseguem ler, e só há o que julgar com camadas e regras definidas. */
    private static boolean layersApply(String rel, boolean java, Compiled c) {
        boolean ts = rel.matches(".*\\.(ts|tsx|js|jsx|mjs)$");
        return (java || ts) && layersConfigured(c);
    }

    private static boolean inAnyLayerPath(Compiled c, String asPath) {
        for (Layer l : c.pol.layers()) {
            if (ArchGlobs.matchesAny(c.pathMatchers.get(l.name()), asPath)) {
                return true;
            }
        }
        return false;
    }

    private static boolean layersConfigured(Compiled c) {
        return !c.layers.isEmpty() && !(c.pol.forbid().isEmpty() && c.pol.allow().isEmpty());
    }

    private static boolean isCommentLine(String stripped) {
        return stripped.startsWith("//") || stripped.startsWith("*") || stripped.startsWith("/*");
    }

    /** Camadas dos módulos importados na linha (nulo quando o import não cai em nenhuma camada). */
    private List<String> importTargets(String line, boolean java, String rel, Compiled c) {
        List<String> targets = new ArrayList<>();
        if (java) {
            Matcher m = JAVA_IMPORT.matcher(line);
            if (m.find()) {
                String fqn = m.group(2);
                boolean packageWildcard = m.group(3) != null && m.group(1) == null;
                // "import a.b.*;" traz os tipos do pacote a.b (ou os aninhados da classe a.b): primeiro como pacote,
                // senão como classe. "import static a.b.C.*;" traz os membros da classe a.b.C.
                String layer = packageWildcard ? layerOfJavaImport(fqn + WILDCARD_MEMBER, c) : null;
                targets.add(layer != null ? layer : layerOfJavaImport(fqn, c));
            }
        } else {
            Matcher m = TS_IMPORT.matcher(line);
            while (m.find()) {
                targets.add(layerOfTsImport(rel, m.group(1), c));
            }
        }
        return targets;
    }

    /** Dependência de uma camada em outra. */
    private record Edge(String from, String to) { }

    private void judge(Edge edge, ArchPlace place, Compiled c, AuditRun run, List<Finding> out) {
        String from = edge.from();
        String to = edge.to();
        String ruleId = "sentinel-arch-layer-" + from + "-" + to;
        for (LayerRule r : c.pol.forbid()) {
            if (r.from().equals(from) && r.to().equals(to)) {
                out.add(archFinding(run, place, new ArchRule(ruleId,
                        r.severity() == null ? Severity.HIGH : r.severity(), Category.ARCHITECTURE,
                        "Camada '" + from + "' não deve depender de '" + to + "'",
                        r.message() == null ? "A política de arquitetura proíbe a dependência " + from + " -> " + to + "." : r.message())));
                return;
            }
        }
        if (c.pol.strict()) {
            for (LayerRule r : c.pol.allow()) {
                if (r.from().equals(from) && r.to().equals(to)) {
                    return;
                }
            }
            out.add(archFinding(run, place, new ArchRule(ruleId, Severity.MEDIUM, Category.ARCHITECTURE,
                    "Dependência não permitida: '" + from + "' -> '" + to + "'",
                    "A política é estrita e não lista a dependência " + from + " -> " + to + " em 'allow'.")));
        }
    }

    private static String declaredPackage(String content) {
        Matcher m = PACKAGE_DECL.matcher(content);
        return m.find() ? m.group(1) : null;
    }

    private String layerOfFile(String rel, String pkg, Compiled c) {
        for (Layer l : c.pol.layers()) {
            if (ArchGlobs.matchesAny(c.pathMatchers.get(l.name()), rel)) {
                return l.name();
            }
        }
        if (pkg != null) {
            for (Layer l : c.pol.layers()) {
                if (ArchGlobs.matchesAnyPackage(c.packagePatterns.get(l.name()), pkg + ".X") || ArchGlobs.matchesAnyPackage(c.packagePatterns.get(l.name()), pkg)) {
                    return l.name();
                }
            }
        }
        return null;
    }

    private String layerOfJavaImport(String fqn, Compiled c) {
        if (!ProjectRoots.owns(c.projectRoots, fqn)) {
            return null;                                       // biblioteca (ex.: org.springframework.data.domain.*): nem por package nem por caminho é camada do projeto
        }
        for (Layer l : c.pol.layers()) {
            if (ArchGlobs.matchesAnyPackage(c.packagePatterns.get(l.name()), fqn)) {
                return l.name();
            }
        }
        String asPath = fqn.replace('.', '/') + ".java";
        for (Layer l : c.pol.layers()) {
            if (ArchGlobs.matchesAny(c.pathMatchers.get(l.name()), asPath)) {
                return l.name();
            }
        }
        return null;
    }

    private String layerOfTsImport(String fromFile, String spec, Compiled c) {
        if (spec.startsWith(".")) {
            Path base = Path.of(fromFile).getParent();
            Path resolved = (base == null ? Path.of(spec) : base.resolve(spec)).normalize();
            String r = resolved.toString().replace('\\', '/');
            if (r.startsWith("..")) {
                return null;
            }
            for (Layer l : c.pol.layers()) {
                for (String suf : TS_SUFFIXES) {
                    if (ArchGlobs.matchesAny(c.pathMatchers.get(l.name()), r + suf)) {
                        return l.name();
                    }
                }
            }
            return null;
        }
        if (!ProjectRoots.ownsTs(c.tsScopes, spec)) {
            return null;                                       // biblioteca de terceiro (ex.: @sentry/utils): não é util do workspace
        }
        for (Layer l : c.pol.layers()) {
            if (ArchGlobs.matchesAnyPackage(c.packagePatterns.get(l.name()), spec)) {
                return l.name();
            }
        }
        return null;
    }

    // ------------------------------------------------------------------ convenções

    private void checkConventions(String rel, String content, Compiled c, AuditRun run, List<Finding> out) {
        for (Convention cv : c.pol.conventions()) {
            if (!ArchGlobs.matchesAny(c.convFiles.get(cv.id()), rel) || ArchGlobs.matchesAny(c.convExclude.get(cv.id()), rel)) {
                continue;
            }
            ArchConventions.apply(cv, rel, content, run, out);
        }
    }

    // ------------------------------------------------------------------ arquivos obrigatórios

    // ------------------------------------------------------------------ utilidades

    /** Onde o problema está. */
    record ArchPlace(String file, int line, String snippet) { }

    /** Qual regra foi violada e como descrevê-la. */
    record ArchRule(String ruleId, Severity severity, Category category, String title, String description) { }

    static Finding archFinding(AuditRun run, ArchPlace place, ArchRule rule) {
        String title = rule.title();
        Finding f = new Finding();
        f.setAuditRun(run);
        f.setToolSource(ANALYZER_NAME);
        f.setCategory(rule.category());
        f.setSeverity(rule.severity());
        f.setRuleId(rule.ruleId());
        f.setTitle(title.length() > TITLE_MAX_CHARS ? title.substring(0, TITLE_MAX_CHARS - ELLIPSIS.length()) + ELLIPSIS : title);
        f.setDescription(rule.description());
        f.setFilePath(place.file());
        f.setLineNumber(place.line());
        if (place.snippet() != null && !place.snippet().isBlank()) {
            f.setCodeSnippet(place.snippet());
        }
        return f;
    }

    private static String rel(Path root, Path file) {
        return root.relativize(file).toString().replace('\\', '/');
    }

    private List<Path> collect(Path root) throws IOException {
        List<Path> files = new ArrayList<>();
        Files.walkFileTree(root, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
                if (!dir.equals(root) && (CleanCodeAnalyzer.IGNORED_DIRS.contains(dir.getFileName().toString().toLowerCase(Locale.ROOT))
                        || dir.getFileName().toString().equals(".git"))) {
                    return FileVisitResult.SKIP_SUBTREE;
                }
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                if (attrs.isRegularFile() && !attrs.isSymbolicLink() && attrs.size() <= MAX_FILE_BYTES && files.size() < MAX_FILES) {
                    files.add(file);
                }
                return files.size() >= MAX_FILES ? FileVisitResult.TERMINATE : FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFileFailed(Path file, IOException exc) {
                return FileVisitResult.CONTINUE;
            }
        });
        // walkFileTree segue a listagem do disco (no ext4, ordem de hash): sem ordenar, o relatório e o corte em
        // MAX_FINDINGS mudariam de uma máquina para outra. Ordem do caminho relativo, com '/' em qualquer sistema.
        files.sort(Comparator.comparing(f -> rel(root, f)));
        return files;
    }

    /** Globs já compilados da política. */
    private static final class Compiled {
        final ArchitecturePolicy pol;
        final List<Layer> layers;
        final Map<String, List<PathMatcher>> pathMatchers = new HashMap<>();
        final Map<String, List<Pattern>> packagePatterns = new HashMap<>();
        final Map<String, List<PathMatcher>> convFiles = new HashMap<>();
        final Map<String, List<PathMatcher>> convExclude = new HashMap<>();
        /** Raízes de pacote do projeto auditado (vazio: desconhecidas, todo import conta como do projeto). */
        List<String> projectRoots = List.of();
        /** Escopos npm ({@code @org}) do workspace auditado (vazio: desconhecidos, todo import com escopo conta como do projeto). */
        List<String> tsScopes = List.of();

        Compiled(ArchitecturePolicy pol) {
            this.pol = pol;
            this.layers = pol.layers();
            for (Layer l : pol.layers()) {
                pathMatchers.put(l.name(), matchers(l.paths()));
                List<Pattern> ps = new ArrayList<>();
                for (String p : l.packages() == null ? List.<String>of() : l.packages()) {
                    ps.add(ArchGlobs.toPattern(p, false));
                }
                packagePatterns.put(l.name(), ps);
            }
            for (Convention cv : pol.conventions()) {
                convFiles.put(cv.id(), matchers(cv.files()));
                convExclude.put(cv.id(), matchers(cv.exclude()));
            }
        }

        private static List<PathMatcher> matchers(List<String> globs) {
            List<PathMatcher> out = new ArrayList<>();
            for (String g : globs == null ? List.<String>of() : globs) {
                for (String variant : expand(g, 0)) {
                    out.add(FileSystems.getDefault().getPathMatcher("glob:" + variant));
                }
            }
            return out;
        }

        /** No glob do Java, {@code a/**}{@code /b} exige ao menos uma pasta no meio; aqui {@code **}{@code /} também vale para zero pastas. */
        private static List<String> expand(String glob, int depth) {
            int i = glob.indexOf(ANY_DIRS);
            if (i < 0 || depth >= MAX_GLOB_EXPANSION_DEPTH) {
                return List.of(glob);
            }
            List<String> out = new ArrayList<>();
            String with = glob.substring(0, i + ANY_DIRS.length() - 1) + glob.substring(i + ANY_DIRS.length() - 1);
            String without = glob.substring(0, i) + "/" + glob.substring(i + ANY_DIRS.length());
            for (String v : expand(without, depth + 1)) {
                out.add(v);
            }
            // mantém o original (uma ou mais pastas); procura o próximo "/**/" depois deste
            String head = with.substring(0, i + ANY_DIRS.length());
            for (String tail : expand(with.substring(i + ANY_DIRS.length()), depth + 1)) {
                out.add(head + tail);
            }
            return out;
        }
    }

    /**
     * Separa código do projeto de biblioteca pelos pacotes que os fontes Java auditados declaram. Os globs de caminho das
     * camadas ({@code **}{@code /repository/**}) descrevem pastas do projeto: um import só é convertido em caminho e
     * comparado com eles quando o pacote importado mora numa raiz do projeto. Assim {@code org.springframework.data.repository.*}
     * deixa de ser a camada repository, sem lista fixa de prefixos de biblioteca (que falharia com projetos que moram dentro
     * do pacote do framework, como o spring-petclinic em {@code org.springframework.samples.petclinic}).
     * <p>Raiz: os pacotes declarados são agrupados pelos dois primeiros segmentos ({@code br.com}, {@code org.springframework})
     * e cada grupo vira o maior prefixo comum entre eles; um grupo de um pacote só vira o pacote pai, para que camadas
     * irmãs sem fonte na árvore auditada continuem contando. Sem nenhum {@code package} declarado não há como separar:
     * a lista fica vazia e vale o comportamento anterior.
     */
    static final class ProjectRoots {
        private static final int MAX_HEADER_LINES = 300;

        private ProjectRoots() { }

        static List<String> of(Path root, List<Path> files) {
            Set<String> pkgs = new java.util.TreeSet<>();
            for (Path f : files) {
                if (f.getFileName().toString().endsWith(".java")) {
                    String pkg = packageOf(f);
                    if (pkg != null) {
                        pkgs.add(pkg);
                    }
                }
            }
            return fromPackages(pkgs);
        }

        static List<String> fromPackages(java.util.Collection<String> packages) {
            Map<String, List<String[]>> groups = new java.util.TreeMap<>();
            for (String p : new java.util.TreeSet<>(packages)) {
                String[] seg = p.split("\\.");
                String key = seg.length >= 2 ? seg[0] + "." + seg[1] : seg[0];
                groups.computeIfAbsent(key, k -> new ArrayList<>()).add(seg);
            }
            List<String> roots = new ArrayList<>();
            for (List<String[]> g : groups.values()) {
                String[] first = g.get(0);
                int common = first.length;
                for (String[] seg : g) {
                    int i = 0;
                    while (i < common && i < seg.length && seg[i].equals(first[i])) {
                        i++;
                    }
                    common = i;
                }
                if (g.size() == 1 && common > 1) {
                    common--;                                   // um pacote só: a raiz é o pai (camadas irmãs contam)
                }
                roots.add(String.join(".", java.util.Arrays.copyOf(first, Math.max(1, common))));
            }
            return roots;
        }

        private static final Pattern TS_PATH_KEY = Pattern.compile("\"(@[\\w.-]+)/[^\"]*\"\\s*:\\s*\\[");
        private static final Pattern PKG_NAME = Pattern.compile("\"name\"\\s*:\\s*\"(@[\\w.-]+)/");

        /**
         * Escopos npm do próprio workspace: chaves de {@code paths} dos {@code tsconfig*.json} ({@code "@org/loja/x": [...]}) e
         * escopo do {@code name} dos {@code package.json}. Dependências ({@code "@sentry/utils": "1.0"}) não entram. Os padrões de
         * pacote da política ({@code @*}{@code /utils}) só valem para esses escopos: sem eles {@code @sentry/utils} viraria a camada util.
         */
        static List<String> tsScopesOf(List<Path> files) {
            Set<String> scopes = new java.util.TreeSet<>();
            for (Path f : files) {
                String name = f.getFileName().toString();
                boolean tsconfig = name.startsWith("tsconfig") && name.endsWith(".json");
                if (!tsconfig && !name.equals("package.json")) {
                    continue;
                }
                try {
                    Matcher m = (tsconfig ? TS_PATH_KEY : PKG_NAME).matcher(Files.readString(f, StandardCharsets.UTF_8));
                    while (m.find()) {
                        scopes.add(m.group(1));
                    }
                } catch (IOException | RuntimeException e) {
                    // ilegível: não contribui com escopo
                }
            }
            return new ArrayList<>(scopes);
        }

        /** Import TS do workspace: sem escopo conhecido, ou sem escopo no import ({@code @/app}, {@code ~/x}), ou escopo declarado. */
        static boolean ownsTs(List<String> scopes, String spec) {
            if (scopes.isEmpty() || !spec.startsWith("@")) {
                return true;
            }
            int slash = spec.indexOf('/');
            return slash <= 1 || scopes.contains(spec.substring(0, slash));
        }

        /**
         * Uma raiz do projeto nunca termina numa pasta de camada: com um pacote só, {@code app.repository.impl} daria a raiz
         * {@code app.repository} e deixaria {@code app.resource} de fora. Tira do fim os segmentos que o caminho de alguma camada
         * já classifica ({@code app.repository} vira {@code app}), mantendo ao menos um segmento.
         */
        static List<String> withoutLayerFolders(List<String> roots, java.util.function.Predicate<String> isLayerPath) {
            List<String> out = new ArrayList<>();
            for (String r : roots) {
                String cur = r;
                while (cur.contains(".") && isLayerPath.test(cur.replace('.', '/') + "/X.java")) {
                    cur = cur.substring(0, cur.lastIndexOf('.'));
                }
                if (!out.contains(cur)) {
                    out.add(cur);
                }
            }
            return out;
        }

        static boolean owns(List<String> roots, String fqn) {
            if (roots.isEmpty()) {
                return true;
            }
            for (String r : roots) {
                if (fqn.equals(r) || fqn.startsWith(r + ".")) {
                    return true;
                }
            }
            return false;
        }

        private static String packageOf(Path file) {
            try (java.io.BufferedReader in = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                String line;
                int n = 0;
                while ((line = in.readLine()) != null && n++ < MAX_HEADER_LINES) {
                    Matcher m = PACKAGE_DECL.matcher(line);
                    if (m.find()) {
                        return m.group(1);
                    }
                }
            } catch (IOException | RuntimeException e) {
                return null;                                   // binário ou codificação inválida
            }
            return null;
        }
    }
}
