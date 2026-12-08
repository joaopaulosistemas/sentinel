package com.sentinel.audit.analyzer.structure;

import com.sentinel.audit.pack.PathRole;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Lê os arquivos de código de um projeto clonado, sem seguir links e sem entrar em pastas que não são do sistema. */
public final class SourceFiles {

    private static final System.Logger LOG = System.getLogger(SourceFiles.class.getName());

    private SourceFiles() {}

    /** Arquivo lido: caminho relativo (com "/") e conteúdo. */
    public record Src(String rel, String text) {}

    static final long MAX_FILE_BYTES = 1024 * 1024;
    private static final Set<String> SKIP_DIRS = Set.of(".git", ".sentinel", ".idea", ".angular", ".nx", "coverage");

    public static final Set<String> JAVA = Set.of(".java");
    public static final Set<String> TS = Set.of(".ts", ".tsx", ".js", ".jsx", ".mjs");

    /**
     * @param includeNonProduction {@code true} traz também testes, exemplos e documentação (para saber quem usa o quê);
     *                             {@code false} só o código de produção (o que se audita)
     */
    public static List<Src> read(Path root, Set<String> extensions, int maxFiles, boolean includeNonProduction) throws IOException {
        Collector collector = new Collector(root, extensions, includeNonProduction);
        Files.walkFileTree(root, collector);
        // Ordena os caminhos (só strings, barato) e só então corta: o subconjunto não depende da ordem do disco.
        List<String> rels = collector.candidates;
        rels.sort(null);
        if (rels.size() > maxFiles) {
            LOG.log(System.Logger.Level.WARNING,
                    "SourceFiles: {0} arquivos candidatos em {1}; analisando só os {2} primeiros por caminho",
                    rels.size(), root, maxFiles);
        }
        List<Src> out = new ArrayList<>(Math.min(rels.size(), Math.max(maxFiles, 0)));
        for (String rel : rels) {
            if (out.size() >= maxFiles) {
                break;
            }
            try {
                out.add(new Src(rel, Files.readString(root.resolve(rel), StandardCharsets.UTF_8)));
            } catch (IOException ignored) {
                // binário ou codificação inesperada: ignora o arquivo e segue para o próximo
            }
        }
        return out;
    }

    /** Percorre a árvore juntando os caminhos dos arquivos de código que interessam (o conteúdo é lido depois do corte). */
    private static final class Collector extends SimpleFileVisitor<Path> {
        private final Path root;
        private final Set<String> extensions;
        private final boolean includeNonProduction;
        final List<String> candidates = new ArrayList<>();

        Collector(Path root, Set<String> extensions, boolean includeNonProduction) {
            this.root = root;
            this.extensions = extensions;
            this.includeNonProduction = includeNonProduction;
        }

        @Override
        public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
            if (dir.equals(root)) {
                return FileVisitResult.CONTINUE;
            }
            if (SKIP_DIRS.contains(dir.getFileName().toString())) {
                return FileVisitResult.SKIP_SUBTREE;
            }
            PathRole role = PathRole.of(rel(root, dir) + "/x");
            if (role == PathRole.GENERATED || (!includeNonProduction && role.isNonProduction())) {
                return FileVisitResult.SKIP_SUBTREE;
            }
            return FileVisitResult.CONTINUE;
        }

        @Override
        public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
            String lower = file.getFileName().toString().toLowerCase(Locale.ROOT);
            if (isCandidate(attrs, lower)) {
                String rel = rel(root, file);
                if (includeNonProduction || !PathRole.of(rel).isNonProduction()) {
                    candidates.add(rel);
                }
            }
            return FileVisitResult.CONTINUE;
        }

        private boolean isCandidate(BasicFileAttributes attrs, String lower) {
            boolean usable = attrs.isRegularFile() && !attrs.isSymbolicLink() && attrs.size() <= MAX_FILE_BYTES;
            return usable && extensions.stream().anyMatch(lower::endsWith)
                    && !lower.endsWith(".d.ts") && !lower.endsWith(".min.js");
        }

        @Override
        public FileVisitResult visitFileFailed(Path file, IOException exc) {
            return FileVisitResult.CONTINUE;
        }
    }

    static String rel(Path root, Path p) {
        return root.relativize(p).toString().replace('\\', '/');
    }
}
