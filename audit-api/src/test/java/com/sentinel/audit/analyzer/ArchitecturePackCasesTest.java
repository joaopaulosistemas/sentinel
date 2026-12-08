package com.sentinel.audit.analyzer;

import com.sentinel.audit.model.AuditRun;
import com.sentinel.audit.model.Finding;
import com.sentinel.audit.pack.AuditPolicy;
import com.sentinel.audit.pack.PackLoader;
import com.sentinel.audit.pack.RemediationCatalog;
import com.sentinel.audit.pack.RemediationDto;
import com.sentinel.audit.pack.RemediationEntry;
import com.sentinel.audit.pack.RulePack;
import com.sentinel.audit.pack.TestPacks;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Roda na CI os casos dos pacotes de arquitetura (os que têm {@code architecture.yml} e {@code tests/}, sem {@code rules/}):
 * cada pasta de {@code <pacote>/tests/} é um projeto mínimo auditado só com o pacote pelo {@link ArchitecturePolicyAnalyzer}.
 * <ul>
 *   <li>{@code esperado.txt} lista {@code regra@arquivo:linha} (componentes: linha 0 e {@code #biblioteca:versão});
 *       achado a mais ou a menos reprova o caso;</li>
 *   <li>{@code ruleid: X} numa linha exige achado X na linha seguinte; {@code ok: X} proíbe.</li>
 * </ul>
 * Também confere que todo achado dos casos recebe a remediação do próprio pacote no catálogo global.
 * Formato descrito em {@code audit-rules/packs/core-architecture/tests/README.md}.
 */
class ArchitecturePackCasesTest {

    private static final Pattern ANOTACAO = Pattern.compile("(ruleid|ok):\\s*([\\w.\\-]+)");

    @TestFactory
    Stream<DynamicTest> casosDosPacotesDeArquitetura() throws IOException {
        List<DynamicTest> testes = new ArrayList<>();
        for (Path pacote : pacotesComCasos()) {
            AuditPolicy pol = AuditPolicy.defaults(List.of(PackLoader.load(pacote)));
            for (Path caso : casos(pacote)) {
                testes.add(DynamicTest.dynamicTest(pacote.getFileName() + "/" + caso.getFileName(), () -> {
                    List<String> problemas = problemas(caso, pol);
                    assertTrue(problemas.isEmpty(), caso + ":\n  " + String.join("\n  ", problemas));
                }));
            }
        }
        assertFalse(testes.isEmpty(), "nenhum caso de pacote de arquitetura encontrado em " + TestPacks.builtinRoot());
        return testes.stream();
    }

    @Test
    void oCoreArchitectureTemCasosPositivosENegativos() throws IOException {
        Path pacote = TestPacks.builtinRoot().resolve("core-architecture");
        assertTrue(pacotesComCasos().contains(pacote), "core-architecture deveria ter casos em tests/");
        List<Path> casos = casos(pacote);
        long comAchado = casos.stream().filter(c -> !esperados(c).isEmpty()).count();
        assertTrue(comAchado > 0, "nenhum caso positivo");
        assertTrue(comAchado < casos.size(), "nenhum caso negativo");
    }

    /** L-045: "order" dentro de borderRadius/sortOrder/reorderItems não é o domínio Pedido; Pedido/Order/PedidoService são. */
    @Test
    void sharedSemRegraDeNegocioNaoCasaIdentificadorGenericoComOrder() throws IOException {
        Path pacote = TestPacks.builtinRoot().resolve("arq-frontend-fsd");
        AuditPolicy pol = AuditPolicy.defaults(List.of(PackLoader.load(pacote)));
        String regra = "sentinel-arch-conv-shared-sem-regra-de-negocio";

        Path negativo = pacote.resolve("tests/shared-sem-regra-de-negocio-falso-positivo");
        assertEquals(List.of(), achados(negativo, pol).stream().map(Finding::getRuleId).filter(regra::equals).toList(),
                "const borderRadius, function sortOrder e reorderItems em shared não são regra de negócio");
        assertEquals(List.of(), problemas(negativo, pol));

        Path positivo = pacote.resolve("tests/shared-com-regra-de-negocio");
        assertEquals(5, achados(positivo, pol).stream().map(Finding::getRuleId).filter(regra::equals).count(),
                "class Pedido, const Order, PedidoService, calcularFatura e pagamentoPadrao devem ter achado");
        assertEquals(List.of(), problemas(positivo, pol));
    }

    @Test
    void todoAchadoDosCasosRecebeARemediacaoDoProprioPacote() throws IOException {
        TestPacks.registry();                          // catálogo global, na ordem do PackRegistry
        try {
            for (Path pacote : pacotesComCasos()) {
                RulePack p = PackLoader.load(pacote);
                Set<String> proprias = p.remediation().stream().map(RemediationEntry::summary).collect(Collectors.toSet());
                AuditPolicy pol = AuditPolicy.defaults(List.of(p));
                Set<String> regras = new TreeSet<>();
                for (Path caso : casos(pacote)) {
                    achados(caso, pol).forEach(f -> regras.add(f.getRuleId()));
                }
                assertFalse(regras.isEmpty(), pacote + ": os casos não geraram nenhum achado");
                for (String regra : regras) {
                    RemediationDto dto = remediacao(regra);
                    assertNotNull(dto, pacote.getFileName() + ": " + regra + " sem remediação");
                    assertTrue(proprias.contains(dto.summary()),
                            pacote.getFileName() + ": a remediação de " + regra + " veio de outro pacote: " + dto.summary());
                }
            }
            // a remediação genérica do core-architecture não pode cobrir a do arq-frontend-fsd
            RemediationDto fsd = remediacao("sentinel-arch-layer-features-pages");
            assertNotNull(fsd);
            assertTrue(fsd.summary().contains("Feature-Sliced"), "remediação do arq-frontend-fsd sobrescrita: " + fsd.summary());
        } finally {
            TestPacks.registry();
        }
    }

    /** Sem isto, uma conferência que nunca reprova passaria em silêncio. */
    @Test
    void aConferenciaReprovaCasoComEsperadoOuAnotacaoErrados() throws IOException {
        Path pacote = TestPacks.builtinRoot().resolve("core-architecture");
        AuditPolicy pol = AuditPolicy.defaults(List.of(PackLoader.load(pacote)));
        Path positivo = pacote.resolve("tests/system-out-em-producao");
        assertEquals(List.of(), problemas(positivo, pol));

        Path semUmAchado = copia(positivo);
        List<String> esperados = esperados(semUmAchado);
        Files.write(semUmAchado.resolve("esperado.txt"), esperados.subList(1, esperados.size()));
        assertTrue(problemas(semUmAchado, pol).stream().anyMatch(x -> x.startsWith("sobrou")), "achado não esperado passou");

        Path comAchadoAMais = copia(positivo);
        Files.writeString(comAchadoAMais.resolve("esperado.txt"), "sentinel-arch-required-file@README.md:0\n",
                java.nio.file.StandardOpenOption.APPEND);
        assertTrue(problemas(comAchadoAMais, pol).stream().anyMatch(x -> x.startsWith("faltou")), "achado esperado ausente passou");

        Path okErrado = copia(positivo);
        Path anotado = anotadoCom(okErrado, "ruleid:");
        Files.writeString(anotado, Files.readString(anotado).replaceFirst("ruleid:", "ok:"));
        assertTrue(problemas(okErrado, pol).stream().anyMatch(x -> x.startsWith("anotado ok")), "ok: sobre achado passou");
    }

    /** Diferenças entre o que o analisador achou no caso e o que o caso declara; vazia quando o caso passa. */
    static List<String> problemas(Path caso, AuditPolicy pol) throws IOException {
        List<Finding> fs = achados(caso, pol);
        List<String> obtidos = fs.stream().map(ArchitecturePackCasesTest::chave).sorted().toList();
        List<String> esperados = esperados(caso).stream().sorted().toList();
        List<String> out = new ArrayList<>();
        List<String> faltam = new ArrayList<>(esperados);
        obtidos.forEach(faltam::remove);
        List<String> sobram = new ArrayList<>(obtidos);
        esperados.forEach(sobram::remove);
        faltam.forEach(x -> out.add("faltou " + x));
        sobram.forEach(x -> out.add("sobrou " + x));
        try (Stream<Path> s = Files.walk(caso)) {
            for (Path a : s.filter(Files::isRegularFile).filter(a -> !a.getFileName().toString().equals("esperado.txt")).sorted().toList()) {
                out.addAll(anotacoes(caso, a, fs));
            }
        }
        return out;
    }

    private static List<String> anotacoes(Path caso, Path arquivo, List<Finding> fs) throws IOException {
        String rel = caso.relativize(arquivo).toString().replace('\\', '/');
        List<String> linhas = Files.readAllLines(arquivo);
        List<String> out = new ArrayList<>();
        for (int i = 0; i < linhas.size(); i++) {
            Matcher m = ANOTACAO.matcher(linhas.get(i));
            while (m.find()) {
                int alvo = i + 2;                      // a anotação da linha i (base 0) fala da linha seguinte (base 1)
                String regra = m.group(2);
                boolean achou = fs.stream().anyMatch(f -> regra.equals(f.getRuleId()) && rel.equals(f.getFilePath())
                        && f.getLineNumber() != null && f.getLineNumber() == alvo);
                if (m.group(1).equals("ruleid") && !achou) {
                    out.add("anotado ruleid sem achado: " + regra + "@" + rel + ":" + alvo);
                } else if (m.group(1).equals("ok") && achou) {
                    out.add("anotado ok mas casou: " + regra + "@" + rel + ":" + alvo);
                }
            }
        }
        return out;
    }

    private static List<Finding> achados(Path caso, AuditPolicy pol) {
        AuditRun run = new AuditRun();
        run.setId(1L);
        return new ArchitecturePolicyAnalyzer().analyze(caso, run, pol).findings();
    }

    private static List<String> esperados(Path caso) {
        try {
            return Files.readAllLines(caso.resolve("esperado.txt")).stream()
                    .map(String::strip).filter(l -> !l.isEmpty() && !l.startsWith("#")).toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String chave(Finding f) {
        String k = f.getRuleId() + "@" + f.getFilePath() + ":" + f.getLineNumber();
        return f.getLineNumber() != null && f.getLineNumber() == 0 && f.getCodeSnippet() != null ? k + "#" + f.getCodeSnippet() : k;
    }

    private static RemediationDto remediacao(String regra) {
        Finding f = new Finding();
        f.setRuleId(regra);
        return RemediationCatalog.forFinding(f);
    }

    private static List<Path> pacotesComCasos() throws IOException {
        try (Stream<Path> s = Files.list(TestPacks.builtinRoot())) {
            return s.filter(p -> Files.isRegularFile(p.resolve("architecture.yml")) && Files.isDirectory(p.resolve("tests"))
                    && !Files.isDirectory(p.resolve("rules"))).sorted().toList();
        }
    }

    private static List<Path> casos(Path pacote) throws IOException {
        try (Stream<Path> s = Files.list(pacote.resolve("tests"))) {
            return s.filter(Files::isDirectory).sorted().toList();
        }
    }

    private static Path copia(Path caso) throws IOException {
        Path destino = Files.createTempDirectory("caso-arq").toRealPath();
        try (Stream<Path> s = Files.walk(caso)) {
            for (Path a : s.sorted(Comparator.comparingInt(Path::getNameCount)).toList()) {
                Path alvo = destino.resolve(caso.relativize(a).toString());
                if (Files.isDirectory(a)) {
                    Files.createDirectories(alvo);
                } else {
                    Files.copy(a, alvo);
                }
            }
        }
        return destino;
    }

    private static Path anotadoCom(Path caso, String marca) throws IOException {
        try (Stream<Path> s = Files.walk(caso)) {
            return s.filter(Files::isRegularFile).filter(a -> {
                try {
                    return Files.readString(a).contains(marca);
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            }).findFirst().orElseThrow(() -> new AssertionError("nenhum arquivo com " + marca + " em " + caso));
        }
    }
}
