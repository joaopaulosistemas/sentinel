package com.sentinel.audit.analyzer.deps;

import com.sentinel.audit.config.JsonMappers;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import org.jboss.logging.Logger;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Lê os manifestos e lockfiles de um projeto e devolve as dependências com versão conhecida.
 * <p>
 * Suporta: {@code pom.xml}, {@code package-lock.json} (v1/v2/v3), {@code yarn.lock}, {@code pnpm-lock.yaml}
 * (v6/v9), {@code package.json} (só quando não há lockfile legível ao lado), {@code build.gradle[.kts]}, {@code requirements*.txt} e {@code *.csproj}.
 * Versões que dependem de BOM/parent/variável não resolvida são ignoradas (não há como saber a versão real).
 */
public final class DependencyExtractor {

    /** Quantas camadas de {@code ${propriedade}} dentro de propriedade o pom.xml resolve. */
    private static final int MAX_PROPERTY_NESTING = 3;
    /** Grupo da versão na expressão de coordenada do Gradle. */
    private static final int GRADLE_VERSION_GROUP = 3;


    private static final Logger LOG = Logger.getLogger(DependencyExtractor.class);
    private static final ObjectMapper MAPPER = JsonMappers.padrao();
    private static final Set<String> IGNORED_DIRS =
            Set.of("node_modules", ".git", ".sentinel", "target", "build", "dist", ".gradle", "venv", ".venv", "__pycache__");
    private static final long MAX_FILE_BYTES = 10L * 1024 * 1024;
    private static final Pattern PROPERTY_REF = Pattern.compile("\\$\\{([^}]+)}");
    private static final Pattern GRADLE_COORD =
            Pattern.compile("[\"']([A-Za-z0-9_.\\-]+):([A-Za-z0-9_.\\-]+):([A-Za-z0-9_.\\-]+)[\"']");
    /** Notação de mapa do Gradle: {@code group: 'x', name: 'y', version: 'z'}. */
    private static final Pattern GRADLE_MAP = Pattern.compile(
            "group\\s*[:=]\\s*[\"']([A-Za-z0-9_.\\-]+)[\"']\\s*,\\s*name\\s*[:=]\\s*[\"']([A-Za-z0-9_.\\-]+)[\"']"
                    + "\\s*,\\s*version\\s*[:=]\\s*[\"']([A-Za-z0-9_.\\-]+)[\"']");
    /** Plugin do Spring Boot com versão fixa: a versão do plugin é a do {@code spring-boot}. */
    private static final Pattern GRADLE_BOOT_PLUGIN = Pattern.compile(
            "id\\s*\\(?\\s*[\"']org\\.springframework\\.boot[\"']\\s*\\)?\\s*version\\s*[\"']([0-9][A-Za-z0-9_.\\-]*)[\"']");
    private static final Pattern PIP_PIN =
            Pattern.compile("^\\s*([A-Za-z0-9][A-Za-z0-9_.\\-]*)(?:\\[[^]]*])?\\s*==\\s*([A-Za-z0-9_.\\-+!]+)");
    private static final Pattern CSPROJ_REF = Pattern.compile(
            "<PackageReference\\s+[^>]*?Include\\s*=\\s*\"([^\"]+)\"[^>]*?Version\\s*=\\s*\"([0-9][^\"]*)\"",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern NPM_RANGE = Pattern.compile("^[\\^~>=<\\s]*v?(\\d+(?:\\.\\d+){0,3}(?:-[\\w.]+)?)");

    private DependencyExtractor() {}

    public static List<Dependency> extract(Path root) {
        List<Path> files;
        try {
            files = manifestCandidates(root);
        } catch (IOException e) {
            LOG.warnf("Erro ao procurar manifestos de dependências: %s", e.getMessage());
            return List.of();
        }
        Set<Dependency> result = new LinkedHashSet<>();
        for (Path file : files) {
            try {
                result.addAll(dependenciesOf(root, file));
            } catch (Exception e) {
                LOG.warnf("Não foi possível ler %s: %s", file.getFileName(), e.getMessage());
            }
        }
        return new ArrayList<>(result);
    }

    /** Arquivos regulares do projeto fora das pastas ignoradas e sem seguir links simbólicos. */
    private static List<Path> manifestCandidates(Path root) throws IOException {
        List<Path> files = new ArrayList<>();
        try (Stream<Path> stream = Files.walk(root)) {
            stream.filter(Files::isRegularFile)
                  .filter(p -> !Files.isSymbolicLink(p))
                  .filter(p -> !inIgnoredDir(root, p))
                  .forEach(files::add);
        }
        return files;
    }

    private static boolean isGradleBuild(String lowerName) {
        return lowerName.equals("build.gradle") || lowerName.equals("build.gradle.kts");
    }

    private static boolean isRequirements(String lowerName) {
        return lowerName.startsWith("requirements") && lowerName.endsWith(".txt");
    }

    /** Dependências declaradas no arquivo, se ele for um manifesto conhecido e de tamanho razoável. */
    private static List<Dependency> dependenciesOf(Path root, Path file) throws Exception {
        if (Files.size(file) > MAX_FILE_BYTES) {
            return List.of();
        }
        String name = file.getFileName().toString();
        String lower = name.toLowerCase(Locale.ROOT);
        String rel = root.relativize(file).toString();
        return switch (name) {
            case "pom.xml" -> fromPom(file, rel);
            case "package-lock.json" -> fromPackageLock(file, rel);
            case "yarn.lock", "pnpm-lock.yaml" -> hasPackageLock(file) ? List.<Dependency>of() : fromOtherNodeLock(file, rel);
            case "package.json" -> isLocked(file) ? List.<Dependency>of() : fromPackageJson(file, rel);
            default -> dependenciesByName(file, lower, rel);
        };
    }

    private static List<Dependency> dependenciesByName(Path file, String lower, String rel) throws Exception {
        if (isGradleBuild(lower)) {
            return fromGradle(file, rel);
        }
        if (isRequirements(lower)) {
            return fromRequirements(file, rel);
        }
        return lower.endsWith(".csproj") ? fromCsproj(file, rel) : List.of();
    }

    private static boolean inIgnoredDir(Path root, Path file) {
        Path rel = root.relativize(file);
        for (int i = 0; i < rel.getNameCount() - 1; i++) {
            if (IGNORED_DIRS.contains(rel.getName(i).toString())) {
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------ Maven

    static List<Dependency> fromPom(Path pom, String rel) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        factory.setXIncludeAware(false);
        factory.setExpandEntityReferences(false);
        Document doc;
        try (var in = Files.newInputStream(pom)) {
            doc = factory.newDocumentBuilder().parse(in);
        }
        Map<String, String> props = new HashMap<>();
        NodeList propNodes = doc.getElementsByTagName("properties");
        for (int i = 0; i < propNodes.getLength(); i++) {
            NodeList kids = propNodes.item(i).getChildNodes();
            for (int j = 0; j < kids.getLength(); j++) {
                if (kids.item(j).getNodeType() == Node.ELEMENT_NODE) {
                    props.put(kids.item(j).getNodeName(), kids.item(j).getTextContent().trim());
                }
            }
        }
        List<Dependency> out = new ArrayList<>();
        NodeList deps = doc.getElementsByTagName("dependency");
        for (int i = 0; i < deps.getLength(); i++) {
            Element dep = (Element) deps.item(i);
            String g = resolve(childText(dep, "groupId"), props);
            String a = childText(dep, "artifactId");
            String v = resolve(childText(dep, "version"), props);
            if (a == null || v == null || g == null) {
                continue;
            }
            out.add(new Dependency("Maven", g + ":" + a, v, rel));
        }
        return out;
    }

    private static String childText(Element parent, String tag) {
        NodeList kids = parent.getChildNodes();
        for (int i = 0; i < kids.getLength(); i++) {
            Node n = kids.item(i);
            if (n.getNodeType() == Node.ELEMENT_NODE && tag.equals(n.getNodeName())) {
                String t = n.getTextContent().trim();
                return t.isEmpty() ? null : t;
            }
        }
        return null;
    }

    private static String resolve(String value, Map<String, String> props) {
        if (value == null) {
            return null;
        }
        String cur = value;
        for (int d = 0; d < MAX_PROPERTY_NESTING && cur.contains("${"); d++) {
            Matcher m = PROPERTY_REF.matcher(cur);
            StringBuilder sb = new StringBuilder();
            while (m.find()) {
                String r = props.get(m.group(1));
                m.appendReplacement(sb, Matcher.quoteReplacement(r != null ? r : m.group()));
            }
            m.appendTail(sb);
            cur = sb.toString();
        }
        return cur.contains("${") ? null : cur;
    }

    // ------------------------------------------------------------------ npm

    static List<Dependency> fromPackageLock(Path file, String rel) throws IOException {
        JsonNode json = MAPPER.readTree(Files.readString(file, StandardCharsets.UTF_8));
        List<Dependency> out = new ArrayList<>();
        JsonNode packages = json.path("packages");
        if (packages.isObject()) { // lockfileVersion 2 e 3
            for (Iterator<Map.Entry<String, JsonNode>> it = packages.properties().iterator(); it.hasNext(); ) {
                Map.Entry<String, JsonNode> e = it.next();
                String key = e.getKey();
                int idx = key.lastIndexOf("node_modules/");
                if (idx < 0 || e.getValue().path("link").asBoolean(false)) {
                    continue; // "" = o próprio projeto
                }
                String name = key.substring(idx + "node_modules/".length());
                String version = e.getValue().path("version").asString("");
                if (!version.isBlank()) {
                    out.add(new Dependency("npm", name, version, rel));
                }
            }
        } else { // lockfileVersion 1
            collectLockV1(json.path("dependencies"), rel, out);
        }
        return out;
    }

    private static void collectLockV1(JsonNode deps, String rel, List<Dependency> out) {
        for (Iterator<Map.Entry<String, JsonNode>> it = deps.properties().iterator(); it.hasNext(); ) {
            Map.Entry<String, JsonNode> e = it.next();
            String version = e.getValue().path("version").asString("");
            if (!version.isBlank() && !version.contains(":") && !version.contains("/")) {
                out.add(new Dependency("npm", e.getKey(), version, rel));
            }
            collectLockV1(e.getValue().path("dependencies"), rel, out);
        }
    }

    static List<Dependency> fromPackageJson(Path file, String rel) throws IOException {
        JsonNode json = MAPPER.readTree(Files.readString(file, StandardCharsets.UTF_8));
        List<Dependency> out = new ArrayList<>();
        for (String section : List.of("dependencies", "devDependencies")) {
            for (Iterator<Map.Entry<String, JsonNode>> it = json.path(section).properties().iterator(); it.hasNext(); ) {
                Map.Entry<String, JsonNode> e = it.next();
                Matcher m = NPM_RANGE.matcher(e.getValue().asString("").trim());
                if (m.find()) {
                    out.add(new Dependency("npm", e.getKey(), m.group(1), rel));
                }
            }
        }
        return out;
    }

    /** O {@code package-lock.json} ao lado tem precedência sobre os lockfiles do Yarn e do pnpm. */
    private static boolean hasPackageLock(Path file) {
        return Files.exists(file.resolveSibling("package-lock.json"));
    }

    private static List<Dependency> fromOtherNodeLock(Path file, String rel) throws IOException {
        return file.getFileName().toString().equals("yarn.lock")
                ? YarnLockReader.read(file, rel)
                : PnpmLockReader.read(file, rel);
    }

    /** Há lockfile que substitui o {@code package.json}? Um lockfile do Yarn/pnpm ilegível não substitui. */
    private static boolean isLocked(Path packageJson) {
        return hasPackageLock(packageJson)
                || Stream.of("yarn.lock", "pnpm-lock.yaml")
                        .map(packageJson::resolveSibling)
                        .anyMatch(DependencyExtractor::hasResolvedVersions);
    }

    private static boolean hasResolvedVersions(Path lock) {
        if (!Files.isRegularFile(lock, LinkOption.NOFOLLOW_LINKS)) {
            return false;
        }
        try {
            return Files.size(lock) <= MAX_FILE_BYTES && !fromOtherNodeLock(lock, "").isEmpty();
        } catch (Exception e) {
            LOG.debugf("Lockfile %s ilegível: %s", lock.getFileName(), e.getMessage()); // extract() já avisa
            return false;
        }
    }

    // ------------------------------------------------------------------ Gradle / pip / NuGet

    static List<Dependency> fromGradle(Path file, String rel) throws IOException {
        List<Dependency> out = new ArrayList<>();
        String text = Files.readString(file, StandardCharsets.UTF_8);
        Matcher m = GRADLE_COORD.matcher(text);
        while (m.find()) {
            out.add(new Dependency("Maven", m.group(1) + ":" + m.group(2), m.group(GRADLE_VERSION_GROUP), rel));
        }
        Matcher map = GRADLE_MAP.matcher(text);
        while (map.find()) {
            out.add(new Dependency("Maven", map.group(1) + ":" + map.group(2), map.group(GRADLE_VERSION_GROUP), rel));
        }
        Matcher boot = GRADLE_BOOT_PLUGIN.matcher(text);
        while (boot.find()) {
            out.add(new Dependency("Maven", "org.springframework.boot:spring-boot", boot.group(1), rel));
        }
        return out;
    }

    static List<Dependency> fromRequirements(Path file, String rel) throws IOException {
        List<Dependency> out = new ArrayList<>();
        for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
            Matcher m = PIP_PIN.matcher(line);
            if (m.find()) {
                out.add(new Dependency("PyPI", m.group(1).toLowerCase(Locale.ROOT).replace('_', '-'), m.group(2), rel));
            }
        }
        return out;
    }

    static List<Dependency> fromCsproj(Path file, String rel) throws IOException {
        List<Dependency> out = new ArrayList<>();
        Matcher m = CSPROJ_REF.matcher(Files.readString(file, StandardCharsets.UTF_8));
        while (m.find()) {
            out.add(new Dependency("NuGet", m.group(1), m.group(2), rel));
        }
        return out;
    }
}
