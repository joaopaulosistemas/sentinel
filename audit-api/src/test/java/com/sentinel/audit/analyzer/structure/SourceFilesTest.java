package com.sentinel.audit.analyzer.structure;

import com.sentinel.audit.analyzer.structure.SourceFiles.Src;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SourceFilesTest {

    @TempDir
    Path root;

    private void write(String rel, String content) throws IOException {
        Path p = root.resolve(rel);
        Files.createDirectories(p.getParent());
        Files.writeString(p, content);
    }

    private static List<String> rels(List<Src> files) {
        return files.stream().map(Src::rel).toList();
    }

    @Test
    void corteEmMaxFilesPegaOsPrimeirosPorCaminhoDeFormaDeterministica() throws IOException {
        for (String n : List.of("e", "b", "d", "a", "c")) {
            write("src/main/java/p/" + n + "/" + n.toUpperCase() + ".java", "class " + n.toUpperCase() + " {}");
        }
        List<String> esperado = List.of(
                "src/main/java/p/a/A.java", "src/main/java/p/b/B.java", "src/main/java/p/c/C.java");

        List<String> primeira = rels(SourceFiles.read(root, SourceFiles.JAVA, 3, false));
        List<String> segunda = rels(SourceFiles.read(root, SourceFiles.JAVA, 3, false));

        assertEquals(esperado, primeira);
        assertEquals(esperado, segunda);
        // o conteúdo é lido depois do corte: cada Src traz o texto do próprio arquivo
        assertEquals(List.of("class A {}", "class B {}", "class C {}"),
                SourceFiles.read(root, SourceFiles.JAVA, 3, false).stream().map(Src::text).toList());
    }

    @Test
    void semCorteDevolveTodosOrdenados() throws IOException {
        write("src/main/java/b/B.java", "class B {}");
        write("src/main/java/a/A.java", "class A {}");
        assertEquals(List.of("src/main/java/a/A.java", "src/main/java/b/B.java"),
                rels(SourceFiles.read(root, SourceFiles.JAVA, 10, false)));
    }

    @Test
    void arquivoMaiorQueUmMegaEExcluido() throws IOException {
        write("src/main/java/Pequeno.java", "class Pequeno {}");
        write("src/main/java/Grande.java", "class Grande {}\n" + "//".repeat((int) SourceFiles.MAX_FILE_BYTES));
        assertEquals(List.of("src/main/java/Pequeno.java"), rels(SourceFiles.read(root, SourceFiles.JAVA, 10, false)));
    }

    @Test
    void symlinkEExcluido() throws IOException {
        write("src/main/java/Real.java", "class Real {}");
        try {
            Files.createSymbolicLink(root.resolve("src/main/java/Link.java"), root.resolve("src/main/java/Real.java"));
        } catch (UnsupportedOperationException | IOException e) {
            org.junit.jupiter.api.Assumptions.assumeTrue(false, "sistema sem symlink");
        }
        assertEquals(List.of("src/main/java/Real.java"), rels(SourceFiles.read(root, SourceFiles.JAVA, 10, false)));
    }

    @Test
    void declaracoesDtsEMinJsSaoExcluidas() throws IOException {
        write("src/app.ts", "export const a = 1;");
        write("src/tipos.d.ts", "export declare const b: number;");
        write("src/lib.min.js", "var c=1;");
        assertEquals(List.of("src/app.ts"), rels(SourceFiles.read(root, SourceFiles.TS, 10, false)));
    }

    @Test
    void naoProducaoSoEntraQuandoPedido() throws IOException {
        write("src/main/java/A.java", "class A {}");
        write("src/test/java/ATest.java", "class ATest {}");
        assertEquals(List.of("src/main/java/A.java"), rels(SourceFiles.read(root, SourceFiles.JAVA, 10, false)));
        assertEquals(2, SourceFiles.read(root, SourceFiles.JAVA, 10, true).size());
    }
}
