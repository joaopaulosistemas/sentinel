package com.sentinel.audit.analyzer;

import com.sentinel.audit.model.AuditRun;
import com.sentinel.audit.model.Finding;
import com.sentinel.audit.pack.AuditPolicy;
import com.sentinel.audit.pack.PackFixtures;
import com.sentinel.audit.pack.PackLoader;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Import curinga ({@code import com.acme.cliente.internal.*;}) nas checagens de módulo (acesso ao interior e ciclo),
 * como a L-013 fez nas camadas. Os testes não dependem da ordem em que o disco lista os arquivos: comparam listas ordenadas.
 */
class ModuleChecksCuringaTest {

    private static final String MODULES = """
            modules:
              - id: modulos
                root: com.acme
                no-cycles: true
                public-api: [api, spi]
                severity: high
            """;

    private static AuditPolicy policy() throws IOException {
        Path dir = PackFixtures.pack(PackFixtures.tempRoot(), "arq", "1.0.0", true);
        PackFixtures.write(dir.resolve("architecture.yml"), MODULES);
        return AuditPolicy.defaults(List.of(PackLoader.load(dir)));
    }

    private static List<Finding> analyze(String... fileAndContent) throws IOException {
        Path p = Files.createTempDirectory("proj").toRealPath();
        for (int i = 0; i < fileAndContent.length; i += 2) {
            PackFixtures.write(p.resolve(fileAndContent[i]), fileAndContent[i + 1]);
        }
        AuditRun run = new AuditRun();
        run.setId(1L);
        return new ArchitecturePolicyAnalyzer().analyze(p, run, policy()).findings();
    }

    private static List<String> rules(List<Finding> fs) {
        return fs.stream().map(f -> f.getRuleId() + "@" + f.getFilePath() + ":" + f.getLineNumber()).sorted().toList();
    }

    @Test
    void importCuringaDoInteriorDeOutroModuloEhProibido() throws IOException {
        List<Finding> fs = analyze(
                "src/com/acme/pedido/P.java",
                "package com.acme.pedido;\nimport com.acme.cliente.internal.*;\nimport static com.acme.cliente.internal.Util.*;\n"
                        + "import com.acme.cliente.internal.Repo.*;\nclass P {}\n");

        assertEquals(List.of(
                "sentinel-arch-module-internal-modulos@src/com/acme/pedido/P.java:2",
                "sentinel-arch-module-internal-modulos@src/com/acme/pedido/P.java:3",
                "sentinel-arch-module-internal-modulos@src/com/acme/pedido/P.java:4"), rules(fs));
        assertTrue(fs.stream().anyMatch(f -> "import com.acme.cliente.internal.*;".equals(f.getCodeSnippet())));
    }

    @Test
    void importCuringaDaApiOuDaRaizDoModuloEhLivre() throws IOException {
        List<Finding> fs = analyze(
                "src/com/acme/pedido/P.java",
                "package com.acme.pedido;\nimport com.acme.cliente.api.*;\nimport com.acme.cliente.spi.*;\nimport com.acme.cliente.*;\n"
                        + "import com.acme.pedido.internal.*;\nimport com.acme.*;\nimport java.util.*;\nclass P {}\n");

        assertEquals(List.of(), rules(fs));
    }

    @Test
    void importCuringaFechaCicloEntreModulos() throws IOException {
        List<Finding> fs = analyze(
                "src/com/acme/pedido/P.java", "package com.acme.pedido.api;\nimport com.acme.cliente.api.*;\nclass A {}\n",
                "src/com/acme/cliente/C.java", "package com.acme.cliente.api;\nimport static com.acme.pedido.api.Fabrica.*;\nclass B {}\n",
                "src/com/acme/relatorio/R.java", "package com.acme.relatorio;\nimport com.acme.pedido.api.*;\nclass R {}\n");

        assertEquals(1, fs.size(), rules(fs).toString());
        assertEquals("sentinel-arch-module-cycle-modulos", fs.get(0).getRuleId());
        assertTrue(fs.get(0).getDescription().contains("cliente") && fs.get(0).getDescription().contains("pedido"));
        assertTrue(!fs.get(0).getDescription().contains("relatorio"));
    }

    @Test
    void importCuringaNaoCriaCicloQuandoADependenciaVaiSoPraUmLado() throws IOException {
        List<Finding> fs = analyze(
                "src/com/acme/pedido/P.java", "package com.acme.pedido;\nimport com.acme.cliente.api.*;\nclass A {}\n",
                "src/com/acme/cliente/C.java", "package com.acme.cliente.api;\nimport java.util.*;\nclass B {}\n");

        assertEquals(List.of(), rules(fs));
    }

    @Test
    void achadosDeModuloSaemNaOrdemDoCaminhoENaoNaDaListagemDoDisco() throws IOException {
        List<String> nomes = List.of("Zeta", "Pedido", "Alfa", "Mu", "Beta", "Omega", "Cliente", "Delta", "Kappa", "Gama");
        String[] arquivos = new String[nomes.size() * 2];
        int i = 0;
        for (String n : nomes) {
            arquivos[i++] = "src/com/acme/pedido/" + n + ".java";
            arquivos[i++] = "package com.acme.pedido;\nimport com.acme.cliente.internal.*;\nclass " + n + " {}\n";
        }

        List<String> caminhos = analyze(arquivos).stream().map(Finding::getFilePath).toList();

        assertEquals(nomes.size(), caminhos.size(), caminhos.toString());
        assertEquals(caminhos.stream().sorted().toList(), caminhos);
    }

    private static final String TS_MODULES = """
            modules:
              - {id: fatias, root: src/features, alias: "@/features", no-cross: true, public-api: [index], severity: medium}
            """;

    private static List<Finding> analyzeTs(String... fileAndContent) throws IOException {
        Path dir = PackFixtures.pack(PackFixtures.tempRoot(), "arq", "1.0.0", true);
        PackFixtures.write(dir.resolve("architecture.yml"), TS_MODULES);
        Path p = Files.createTempDirectory("proj").toRealPath();
        for (int i = 0; i < fileAndContent.length; i += 2) {
            PackFixtures.write(p.resolve(fileAndContent[i]), fileAndContent[i + 1]);
        }
        AuditRun run = new AuditRun();
        run.setId(1L);
        return new ArchitecturePolicyAnalyzer().analyze(p, run, AuditPolicy.defaults(List.of(PackLoader.load(dir)))).findings();
    }

    @Test
    void importCuringaTypeScriptDeOutraFatiaEhJulgadoComoOsDemais() throws IOException {
        List<Finding> fs = analyzeTs(
                "src/features/login/ui/Login.tsx",
                "import * as Carrinho from '@/features/carrinho/ui/Carrinho';\nexport * from '../../carrinho/model';\nimport * as Mine from './util';\n");

        assertEquals(List.of(
                "sentinel-arch-module-cross-fatias@src/features/login/ui/Login.tsx:1",
                "sentinel-arch-module-cross-fatias@src/features/login/ui/Login.tsx:2",
                "sentinel-arch-module-internal-fatias@src/features/login/ui/Login.tsx:1",
                "sentinel-arch-module-internal-fatias@src/features/login/ui/Login.tsx:2"), rules(fs));
    }
}
