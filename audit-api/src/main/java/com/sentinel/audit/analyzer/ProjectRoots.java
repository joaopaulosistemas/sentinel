package com.sentinel.audit.analyzer;

import org.jboss.logging.Logger;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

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
final class ProjectRoots {
    private static final Logger LOG = Logger.getLogger(ProjectRoots.class);
    private static final Pattern PACKAGE_DECL = Pattern.compile("^\\s*package\\s+([\\w.]+)\\s*;", Pattern.MULTILINE);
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
                LOG.debugf("arquivo ilegível, não contribui com escopo (%s): %s", f, e.getMessage());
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
