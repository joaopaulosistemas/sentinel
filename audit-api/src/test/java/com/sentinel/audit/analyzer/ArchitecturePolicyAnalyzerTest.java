package com.sentinel.audit.analyzer;

import com.sentinel.audit.model.AuditRun;
import com.sentinel.audit.model.Finding;
import com.sentinel.audit.model.Severity;
import com.sentinel.audit.pack.AuditPolicy;
import com.sentinel.audit.pack.PackFixtures;
import com.sentinel.audit.pack.PackLoader;
import com.sentinel.audit.pack.RulePack;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

class ArchitecturePolicyAnalyzerTest {

    private static final String POLICY = """
            layers:
              - {name: resource, paths: ["**/resource/**"]}
              - {name: service, paths: ["**/service/**"]}
              - {name: repository, paths: ["**/repository/**"], packages: ["*.repository.*"]}
              - {name: ui, paths: ["src/ui/**"]}
              - {name: api, paths: ["src/api/**"], packages: ["@app/api*"]}
            forbid:
              - {from: resource, to: repository, severity: high, message: "Passe pelo serviço"}
              - {from: ui, to: api}
            conventions:
              - id: roles
                files: ["**/resource/**/*.java"]
                exclude: ["**/*Test.java"]
                require: "@RolesAllowed"
                severity: medium
              - id: sem-print
                files: ["**/*.java"]
                forbid: "System\\\\.out\\\\.print"
                severity: low
            required-files:
              - {path: README.md, severity: low}
              - {path: "docs/*.md"}
            """;

    private static AuditRun run() {
        AuditRun r = new AuditRun();
        r.setId(1L);
        return r;
    }

    private static AuditPolicy policy(String architectureYaml) throws IOException {
        Path root = PackFixtures.tempRoot();
        Path dir = PackFixtures.pack(root, "arq", "1.0.0", true);
        PackFixtures.write(dir.resolve("architecture.yml"), architectureYaml);
        RulePack p = PackLoader.load(dir);
        return AuditPolicy.defaults(List.of(p));
    }

    private static Path project(String... fileAndContent) throws IOException {
        Path p = Files.createTempDirectory("proj").toRealPath();
        for (int i = 0; i < fileAndContent.length; i += 2) {
            PackFixtures.write(p.resolve(fileAndContent[i]), fileAndContent[i + 1]);
        }
        return p;
    }

    private static List<Finding> analyze(Path proj, AuditPolicy pol) {
        return new ArchitecturePolicyAnalyzer().analyze(proj, run(), pol).findings();
    }

    private static List<String> rules(List<Finding> fs) {
        return fs.stream().map(f -> f.getRuleId() + "@" + f.getFilePath() + ":" + f.getLineNumber()).sorted().collect(Collectors.toList());
    }

    @Test
    void semPoliticaNaoFazNada() throws IOException {
        Path proj = project("a/resource/X.java", "import a.repository.Y;\n");
        assertEquals(0, new ArchitecturePolicyAnalyzer().analyze(proj, run()).findings().size());
        assertEquals(0, analyze(proj, AuditPolicy.defaults(List.of())).size());
    }

    @Test
    void detectaImportJavaProibidoEntreCamadas() throws IOException {
        Path proj = project(
                "src/main/java/app/resource/PedidoResource.java",
                "package app.resource;\n\nimport app.service.PedidoService;\nimport app.repository.PedidoRepository;\n// import app.repository.Comentado;\n@RolesAllowed(\"x\") class PedidoResource {}\n",
                "src/main/java/app/service/PedidoService.java",
                "package app.service;\nimport app.repository.PedidoRepository;\nclass PedidoService {}\n",
                "README.md", "x", "docs/a.md", "x");

        List<Finding> fs = analyze(proj, policy(POLICY));

        assertEquals(List.of("sentinel-arch-layer-resource-repository@src/main/java/app/resource/PedidoResource.java:4"), rules(fs));
        Finding f = fs.get(0);
        assertEquals(Severity.HIGH, f.getSeverity());
        assertEquals("Passe pelo serviço", f.getDescription());
        assertEquals("import app.repository.PedidoRepository;", f.getCodeSnippet());
        assertEquals(com.sentinel.audit.model.Category.ARCHITECTURE, f.getCategory());
    }

    @Test
    void importCuringaDePacoteDeOutraCamadaTambemEhJulgado() throws IOException {
        // "import app.repository.*;" importa o pacote inteiro: a camada vem do pacote, não de "app/repository.java"
        Path proj = project(
                "src/main/java/app/resource/PedidoResource.java",
                "package app.resource;\n\nimport app.service.*;\nimport app.repository.*;\n@RolesAllowed(\"x\") class PedidoResource {}\n",
                "src/main/java/app/resource/ClienteResource.java",
                "package app.resource;\nimport static app.repository.Consultas.*;\n@RolesAllowed(\"x\") class ClienteResource {}\n",
                "README.md", "x", "docs/a.md", "x");

        List<Finding> fs = analyze(proj, policy(POLICY));

        assertEquals(List.of(
                "sentinel-arch-layer-resource-repository@src/main/java/app/resource/ClienteResource.java:2",
                "sentinel-arch-layer-resource-repository@src/main/java/app/resource/PedidoResource.java:4"), rules(fs));
        assertEquals("import app.repository.*;", fs.stream()
                .filter(f -> f.getFilePath().endsWith("PedidoResource.java")).findFirst().orElseThrow().getCodeSnippet());
        assertEquals("import static app.repository.Consultas.*;", fs.stream()
                .filter(f -> f.getFilePath().endsWith("ClienteResource.java")).findFirst().orElseThrow().getCodeSnippet());
    }

    @Test
    void achadosSaemNaOrdemDoCaminhoENaoNaDaListagemDoDisco() throws IOException {
        // a ordem em que o sistema de arquivos lista as pastas varia de máquina para máquina (ext4 ordena por hash);
        // o relatório e o corte em MAX_FINDINGS precisam sair iguais em qualquer uma: ordem do caminho relativo
        List<String> nomes = List.of("Zeta", "Pedido", "Alfa", "Mu", "Beta", "Omega", "Cliente", "Delta", "Kappa", "Gama");
        String[] arquivos = new String[nomes.size() * 2 + 4];
        int i = 0;
        for (String n : nomes) {
            arquivos[i++] = "src/main/java/app/resource/" + n + "Resource.java";
            arquivos[i++] = "package app.resource;\nimport app.repository.*;\n@RolesAllowed(\"x\") class " + n + "Resource {}\n";
        }
        arquivos[i++] = "README.md";
        arquivos[i++] = "x";
        arquivos[i++] = "docs/a.md";
        arquivos[i] = "x";

        List<String> naOrdemDoRelatorio = analyze(project(arquivos), policy(POLICY)).stream().map(Finding::getFilePath).toList();

        assertEquals(nomes.size(), naOrdemDoRelatorio.size(), naOrdemDoRelatorio.toString());
        assertEquals(naOrdemDoRelatorio.stream().sorted().toList(), naOrdemDoRelatorio);
    }

    @Test
    void importCuringaSoCaiNaCamadaPeloPacoteQueImporta() throws IOException {
        // por caminho e por pacote: só o pacote importado conta; nome parecido, pacote de fora e mesma camada não reportam
        String soPorPacote = POLICY.replace("paths: [\"**/repository/**\"], packages:", "paths: [\"nada/**\"], packages:");
        assertFalse(soPorPacote.equals(POLICY), "a política só por pacote precisa diferir da original");
        Path proj = project(
                "src/main/java/app/resource/PedidoResource.java",
                "package app.resource;\nimport app.repositoryutil.*;\nimport java.util.*;\nimport app.resource.dto.*;\nimport app.service.*;\n"
                        + "// import app.repository.*;\n@RolesAllowed(\"x\") class PedidoResource {}\n",
                "src/main/java/app/resource/ClienteResource.java",
                "package app.resource;\nimport app.repository.*;\n@RolesAllowed(\"x\") class ClienteResource {}\n",
                "README.md", "x", "docs/a.md", "x");

        assertEquals(List.of("sentinel-arch-layer-resource-repository@src/main/java/app/resource/ClienteResource.java:2"),
                rules(analyze(proj, policy(POLICY))));
        assertEquals(List.of("sentinel-arch-layer-resource-repository@src/main/java/app/resource/ClienteResource.java:2"),
                rules(analyze(proj, policy(soPorPacote))), "a camada também casa só pelo padrão de pacote");
    }

    @Test
    void camadaDoArquivoTambemVemDoPacoteDeclarado() throws IOException {
        // o arquivo está fora de qualquer pasta de camada, mas declara o pacote do repositório; importa o resource
        Path proj = project("outro/Solto.java", "package app.repository.impl;\nimport app.resource.X;\nclass Solto {}\n",
                "README.md", "x", "docs/a.md", "x");
        String yaml = POLICY.replace("forbid:\n", "forbid:\n  - {from: repository, to: resource}\n");
        yaml = yaml.replace("paths: [\"**/resource/**\"]}", "paths: [\"**/resource/**\"], packages: [\"*.resource.*\"]}");

        assertEquals(List.of("sentinel-arch-layer-repository-resource@outro/Solto.java:2"), rules(analyze(proj, policy(yaml))));
    }

    @Test
    void detectaImportTypeScriptRelativoEPorPacote() throws IOException {
        Path proj = project(
                "src/ui/Tela.tsx",
                "import React from 'react';\nimport { x } from '../api/client';\nimport y from \"@app/api/outro\";\nconst z = require('./local');\n",
                "src/ui/local.ts", "export const a = 1;\n",
                "src/api/client.ts", "export const x = 1;\n",
                "README.md", "x", "docs/a.md", "x");

        List<Finding> fs = analyze(proj, policy(POLICY));

        assertEquals(List.of("sentinel-arch-layer-ui-api@src/ui/Tela.tsx:2", "sentinel-arch-layer-ui-api@src/ui/Tela.tsx:3"), rules(fs));
        assertEquals(Severity.MEDIUM, fs.get(0).getSeverity(), "sem severidade declarada: padrão do carregador");
    }

    // ------------------------------------------------------------ L-022: biblioteca não é camada do projeto

    private static List<String> camadas(Path proj) {
        RulePack arq = PackLoader.load(com.sentinel.audit.pack.TestPacks.builtinRoot().resolve("core-architecture"));
        return analyze(proj, AuditPolicy.defaults(List.of(arq))).stream()
                .filter(f -> f.getRuleId().startsWith("sentinel-arch-layer-"))
                .map(f -> f.getRuleId() + "@" + f.getFilePath() + ":" + f.getLineNumber()).sorted().toList();
    }

    @Test
    void importDeBibliotecaComPastaRepositoryNaoViraCamadaDoProjeto() throws IOException {
        // org.springframework.data.repository.* casaria com o glob **/repository/** se fosse lido como caminho do projeto
        Path proj = project(
                "src/main/java/br/com/acme/pedidos/resource/PedidoResource.java",
                "package br.com.acme.pedidos.resource;\nimport org.springframework.data.repository.CrudRepository;\n"
                        + "import org.springframework.data.repository.*;\nimport static org.springframework.data.repository.query.Param.X;\n"
                        + "import jakarta.data.repository.Repository;\nimport br.com.acme.pedidos.service.PedidoService;\n"
                        + "@RolesAllowed(\"x\") class PedidoResource {}\n",
                "src/main/java/br/com/acme/pedidos/service/PedidoService.java",
                "package br.com.acme.pedidos.service;\nimport br.com.acme.pedidos.repository.PedidoRepository;\nclass PedidoService {}\n",
                "src/main/java/br/com/acme/pedidos/repository/PedidoRepository.java",
                "package br.com.acme.pedidos.repository;\nimport org.springframework.data.repository.CrudRepository;\n"
                        + "interface PedidoRepository extends CrudRepository<Object, Long> {}\n");

        assertEquals(List.of(), camadas(proj));
    }

    @Test
    void importDeCamadaDoProjetoContinuaViolandoMesmoComImportDeBibliotecaAoLado() throws IOException {
        Path proj = project(
                "src/main/java/br/com/acme/pedidos/resource/PedidoResource.java",
                "package br.com.acme.pedidos.resource;\nimport org.springframework.data.repository.CrudRepository;\n"
                        + "import br.com.acme.pedidos.repository.PedidoRepository;\n@RolesAllowed(\"x\") class PedidoResource {}\n",
                "src/main/java/br/com/acme/pedidos/repository/PedidoRepository.java",
                "package br.com.acme.pedidos.repository;\ninterface PedidoRepository {}\n");

        assertEquals(List.of("sentinel-arch-layer-resource-repository@src/main/java/br/com/acme/pedidos/resource/PedidoResource.java:3"),
                camadas(proj));
    }

    @Test
    void camadaDoProjetoSemFonteNaPastaAuditadaAindaContaPelaRaizDoProjeto() throws IOException {
        // auditoria parcial: o repositório não está na árvore, mas o pacote é da mesma raiz do projeto (br.com.acme.pedidos)
        Path proj = project(
                "src/main/java/br/com/acme/pedidos/resource/PedidoResource.java",
                "package br.com.acme.pedidos.resource;\nimport br.com.acme.pedidos.repository.PedidoRepository;\n@RolesAllowed(\"x\") class PedidoResource {}\n",
                "src/main/java/br/com/acme/pedidos/service/PedidoService.java", "package br.com.acme.pedidos.service;\nclass PedidoService {}\n");

        assertEquals(List.of("sentinel-arch-layer-resource-repository@src/main/java/br/com/acme/pedidos/resource/PedidoResource.java:2"),
                camadas(proj));
    }

    @Test
    void projetoDentroDoPacoteDoFrameworkSeparaOProjetoDaBiblioteca() throws IOException {
        // estilo spring-petclinic: o projeto mora em org.springframework.samples.petclinic; uma lista fixa de prefixos
        // de biblioteca (org.springframework.) esconderia a violação real, e a raiz do projeto não esconde
        Path proj = project(
                "src/main/java/org/springframework/samples/petclinic/controller/OwnerController.java",
                "package org.springframework.samples.petclinic.controller;\nimport org.springframework.data.repository.Repository;\n"
                        + "import org.springframework.samples.petclinic.repository.OwnerRepository;\nclass OwnerController {}\n",
                "src/main/java/org/springframework/samples/petclinic/repository/OwnerRepository.java",
                "package org.springframework.samples.petclinic.repository;\nimport org.springframework.data.repository.Repository;\n"
                        + "interface OwnerRepository extends Repository<Object, Integer> {}\n",
                "src/main/java/org/springframework/samples/petclinic/model/Owner.java",
                "package org.springframework.samples.petclinic.model;\nclass Owner {}\n");

        assertEquals(List.of("sentinel-arch-layer-resource-repository@src/main/java/org/springframework/samples/petclinic/controller/OwnerController.java:3"),
                camadas(proj));
    }

    @Test
    void raizesDoProjetoVemDosPacotesDeclarados() {
        List<String> roots = ArchitecturePolicyAnalyzer.ProjectRoots.fromPackages(List.of(
                "org.springframework.samples.petclinic.owner", "org.springframework.samples.petclinic.vet",
                "br.com.acme.pedidos.resource", "app", "com.exemplo.api.service"));

        assertEquals(List.of("app", "br.com.acme.pedidos", "com.exemplo.api", "org.springframework.samples.petclinic"), roots);
        assertTrue(ArchitecturePolicyAnalyzer.ProjectRoots.owns(roots, "br.com.acme.pedidos.repository.PedidoRepository"));
        assertTrue(ArchitecturePolicyAnalyzer.ProjectRoots.owns(roots, "app"));
        assertFalse(ArchitecturePolicyAnalyzer.ProjectRoots.owns(roots, "org.springframework.data.repository.CrudRepository"));
        assertFalse(ArchitecturePolicyAnalyzer.ProjectRoots.owns(roots, "br.com.acme.pedidosx.repository.X"), "prefixo só conta em fronteira de pacote");
        assertFalse(ArchitecturePolicyAnalyzer.ProjectRoots.owns(roots, "jakarta.data.repository.Repository"));
        assertTrue(ArchitecturePolicyAnalyzer.ProjectRoots.owns(List.of(), "org.springframework.data.repository.CrudRepository"),
                "sem pacotes declarados, tudo conta como do projeto (comportamento anterior)");
    }

    @Test
    void semPacoteDeclaradoMantemAClassificacaoPorCaminho() throws IOException {
        // sem 'package' nos fontes não há como separar projeto de biblioteca: fica o comportamento anterior
        Path proj = project("a/resource/X.java", "import a.repository.Y;\n@RolesAllowed(\"x\") class X {}\n");

        assertEquals(List.of("sentinel-arch-layer-resource-repository@a/resource/X.java:1"), camadas(proj));
    }

    // ------------------------------------------------------------ L-023: packages genéricos não casam com biblioteca

    private static List<String> camadasDoPack(Path proj, String pack) {
        return analyze(proj, builtin(pack)).stream()
                .filter(f -> f.getRuleId().startsWith("sentinel-arch-layer-"))
                .map(f -> f.getRuleId() + "@" + f.getFilePath() + ":" + f.getLineNumber()).sorted().toList();
    }

    @Test
    void hexagonalNaoTrataImportDeBibliotecaComoAdaptador() throws IOException {
        // *.inbound.* casaria org.springframework.integration.inbound.X e *.infrastructure.* casaria io.micronaut.infrastructure.Y:
        // o domínio e a aplicação "dependeriam" de um adaptador que é só biblioteca
        Path proj = project(
                "src/main/java/br/com/acme/pedidos/domain/Pedido.java",
                "package br.com.acme.pedidos.domain;\nimport org.springframework.integration.inbound.Canal;\nimport io.micronaut.infrastructure.*;\n"
                        + "import static io.grpc.inbound.Algo.criar;\nclass Pedido {}\n",
                "src/main/java/br/com/acme/pedidos/application/CriarPedido.java",
                "package br.com.acme.pedidos.application;\nimport org.springframework.data.domain.Pageable;\nimport org.springframework.security.config.Customizer;\n"
                        + "import com.zaxxer.hikari.outbound.Pool;\nimport br.com.acme.pedidos.domain.Pedido;\nclass CriarPedido {}\n");

        assertEquals(List.of(), camadasDoPack(proj, "arq-hexagonal"));
    }

    @Test
    void hexagonalContinuaPegandoImportDoProjetoPeloPackageMesmoComBibliotecaAoLado() throws IOException {
        Path proj = project(
                "src/main/java/br/com/acme/pedidos/domain/Pedido.java",
                "package br.com.acme.pedidos.domain;\nimport org.springframework.data.domain.Page;\nimport br.com.acme.pedidos.adapter.out.PedidoJpa;\nclass Pedido {}\n",
                "src/main/java/br/com/acme/pedidos/adapter/out/PedidoJpa.java", "package br.com.acme.pedidos.adapter.out;\nclass PedidoJpa {}\n");

        assertEquals(List.of("sentinel-arch-layer-domain-adapter-out@src/main/java/br/com/acme/pedidos/domain/Pedido.java:3"),
                camadasDoPack(proj, "arq-hexagonal"));
    }

    @Test
    void importDeOutraRaizDoProjetoMonorepoContinuaContandoPeloPackage() throws IOException {
        // duas raízes do projeto (br.com.acme e com.acme.shared): o import da segunda tem de continuar sendo do projeto
        Path proj = project(
                "svc/src/main/java/br/com/acme/pedidos/domain/Pedido.java",
                "package br.com.acme.pedidos.domain;\nimport com.acme.shared.adapter.outbound.Jpa;\nclass Pedido {}\n",
                "shared/src/main/java/com/acme/shared/adapter/outbound/Jpa.java", "package com.acme.shared.adapter.outbound;\nclass Jpa {}\n");

        assertEquals(List.of("sentinel-arch-layer-domain-adapter-out@svc/src/main/java/br/com/acme/pedidos/domain/Pedido.java:2"),
                camadasDoPack(proj, "arq-hexagonal"));
    }

    @Test
    void nxNaoTrataBibliotecaDeTerceiroComoUtilDoWorkspace() throws IOException {
        // @sentry/utils e @ngneat/utils casariam @*/utils; o escopo @org vem do tsconfig.base.json do workspace
        Path proj = project(
                "tsconfig.base.json", "{ \"compilerOptions\": { \"paths\": { \"@org/loja/util-formato\": [\"libs/loja/util-formato/src/index.ts\"] } } }\n",
                "libs/loja/data-access-itens/src/d.ts",
                "import { a } from '@sentry/utils';\nimport { b } from '@ngneat/utils';\nimport { c } from '@acme/ui';\nexport const d = 1;\n",
                "libs/loja/util-formato/src/index.ts", "export const f = 1;\n");

        assertEquals(List.of(), camadasDoPack(proj, "arq-angular-nx"));
    }

    @Test
    void nxContinuaPegandoImportDoEscopoDoWorkspaceMesmoComBibliotecaAoLado() throws IOException {
        Path proj = project(
                "tsconfig.base.json", "{ \"compilerOptions\": { \"paths\": { \"@org/loja/feature-carrinho\": [\"libs/loja/feature-carrinho/src/index.ts\"] } } }\n",
                "libs/loja/util-formato/src/f.ts", "import { z } from '@sentry/utils';\nimport { c } from '@org/loja/feature-carrinho';\n",
                "libs/loja/feature-carrinho/src/index.ts", "export const c = 1;\n");

        assertEquals(List.of("sentinel-arch-layer-nx-util-nx-feature@libs/loja/util-formato/src/f.ts:2"), camadasDoPack(proj, "arq-angular-nx"));
    }

    @Test
    void escoposDoWorkspaceVemDoTsconfigEDoPackageJsonEIgnoraDependencias() throws IOException {
        Path proj = project(
                "tsconfig.base.json", "{ \"compilerOptions\": { \"paths\": { \"@org/a\": [\"x\"], \"@/app/*\": [\"src/app/*\"], \"~/x\": [\"y\"] } } }\n",
                "libs/b/package.json", "{ \"name\": \"@outro/b\", \"dependencies\": { \"@sentry/utils\": \"1.0.0\" } }\n",
                "package.json", "{ \"name\": \"raiz-sem-escopo\" }\n");
        List<Path> arquivos;
        try (var s = Files.walk(proj)) {
            arquivos = s.filter(Files::isRegularFile).sorted().toList();
        }

        List<String> escopos = ArchitecturePolicyAnalyzer.ProjectRoots.tsScopesOf(arquivos);

        assertEquals(List.of("@org", "@outro"), escopos, "dependências e aliases sem escopo não entram");
        assertTrue(ArchitecturePolicyAnalyzer.ProjectRoots.ownsTs(escopos, "@org/loja/util-x"));
        assertTrue(ArchitecturePolicyAnalyzer.ProjectRoots.ownsTs(escopos, "@/shared/lib"), "alias '@/' é do projeto");
        assertFalse(ArchitecturePolicyAnalyzer.ProjectRoots.ownsTs(escopos, "@sentry/utils"));
        assertFalse(ArchitecturePolicyAnalyzer.ProjectRoots.ownsTs(escopos, "@orgx/y"), "escopo só conta inteiro");
        assertTrue(ArchitecturePolicyAnalyzer.ProjectRoots.ownsTs(List.of(), "@sentry/utils"),
                "sem escopo conhecido, tudo conta como do projeto (comportamento anterior)");
    }

    @Test
    void modoEstritoSoAceitaDependenciasListadasEmAllow() throws IOException {
        String yaml = """
                layers:
                  - {name: web, paths: ["web/**"]}
                  - {name: core, paths: ["core/**"]}
                  - {name: data, paths: ["data/**"]}
                strict: true
                allow:
                  - {from: web, to: core}
                  - {from: core, to: data}
                """;
        Path proj = project("web/A.ts", "import '../core/b';\nimport '../data/c';\n", "core/b.ts", "import '../data/c';\n", "data/c.ts", "export {};\n");

        List<Finding> fs = analyze(proj, policy(yaml));

        assertEquals(List.of("sentinel-arch-layer-web-data@web/A.ts:2"), rules(fs));
        assertEquals(Severity.MEDIUM, fs.get(0).getSeverity());
    }

    @Test
    void convencaoExigeEProibeTrechos() throws IOException {
        Path proj = project(
                "a/resource/SemRole.java", "class SemRole {}\n",
                "a/resource/ComRole.java", "@RolesAllowed(\"x\") class ComRole {}\n",
                "a/resource/SemRoleTest.java", "class SemRoleTest {}\n",
                "a/service/Log.java", "class Log {\n  void f() {\n    System.out.println(\"x\");\n  }\n}\n",
                "README.md", "x", "docs/a.md", "x");

        List<Finding> fs = analyze(proj, policy(POLICY));

        assertEquals(List.of("sentinel-arch-conv-roles@a/resource/SemRole.java:1", "sentinel-arch-conv-sem-print@a/service/Log.java:3"), rules(fs));
        assertEquals("System.out.print", fs.stream().filter(f -> f.getRuleId().endsWith("sem-print")).findFirst().get().getCodeSnippet());
    }

    @Test
    void arquivosObrigatoriosAceitamGlob() throws IOException {
        Path proj = project("docs/guia.md", "x");
        List<Finding> fs = analyze(proj, policy(POLICY));
        assertEquals(List.of("sentinel-arch-required-file@README.md:0"), rules(fs), "docs/*.md existe, README.md não");
    }

    @Test
    void ignoraPastasDeDependenciaELinks() throws IOException {
        Path proj = project("node_modules/x/resource/A.java", "import a.repository.B;\n", "README.md", "x", "docs/a.md", "x");
        Files.createSymbolicLink(proj.resolve("link"), Path.of("/etc"));
        assertEquals(List.of(), rules(analyze(proj, policy(POLICY))));
    }

    @Test
    void regexLentaNaoTravaAAuditoria() throws IOException {
        String yaml = """
                conventions:
                  - id: catastrofica
                    files: ["**/*.txt"]
                    forbid: "(a+)+$"
                    severity: low
                """;
        Path proj = project("x.txt", "a".repeat(60) + "!\n");
        long t = System.nanoTime();
        List<Finding> fs = analyze(proj, policy(yaml));
        assertTrue((System.nanoTime() - t) / 1_000_000_000L < 20, "deve abortar pelo orçamento de tempo");
        assertEquals(0, fs.size());
    }

    // ------------------------------------------------------------------ componentes

    private static final String POM = """
            <project xmlns="http://maven.apache.org/POM/4.0.0">
              <modelVersion>4.0.0</modelVersion><groupId>g</groupId><artifactId>a</artifactId><version>1</version>
              <dependencies>
                <dependency><groupId>log4j</groupId><artifactId>log4j</artifactId><version>1.2.17</version></dependency>
                <dependency><groupId>org.apache.logging.log4j</groupId><artifactId>log4j-core</artifactId><version>2.14.1</version></dependency>
                <dependency><groupId>com.google.guava</groupId><artifactId>guava</artifactId><version>33.0.0-jre</version></dependency>
              </dependencies>
            </project>
            """;

    @Test
    void politicaDeComponentes() throws IOException {
        String yaml = """
                components:
                  forbidden:
                    - {dep: "log4j:log4j", reason: "descontinuada"}
                  min-version:
                    - {dep: "org.apache.logging.log4j:log4j-core", version: ">=2.17.1", severity: critical}
                  required:
                    - {dep: "org.slf4j:*"}
                """;
        Path proj = project("pom.xml", POM);

        List<Finding> fs = analyze(proj, policy(yaml));

        assertEquals(List.of("sentinel-comp-forbidden@pom.xml:0", "sentinel-comp-min-version@pom.xml:0",
                "sentinel-comp-required@(dependências):0"), rules(fs));
        Finding min = fs.stream().filter(f -> f.getRuleId().endsWith("min-version")).findFirst().get();
        assertEquals(Severity.CRITICAL, min.getSeverity());
        assertTrue(min.getTitle().contains("2.14.1"));
        assertEquals(com.sentinel.audit.model.Category.DEPENDENCY, min.getCategory());
        assertEquals("descontinuada", fs.stream().filter(f -> f.getRuleId().endsWith("forbidden")).findFirst().get().getDescription().split(" \\(")[0]);
    }

    @Test
    void versaoDesconhecidaNaoReprovaPorVersaoMinima() throws IOException {
        String yaml = "components:\n  min-version:\n    - {dep: \"com.google.guava:guava\", version: \">=99\"}\n";
        String pom = POM.replace("33.0.0-jre", "${guava.version}");
        assertEquals(0, analyze(project("pom.xml", pom), policy(yaml)).size(), "não dá para saber: não acusa");
    }

    @Test
    void listaAprovadaIgnoraLockfilesETransitivas() throws IOException {
        String yaml = "components:\n  approved-only:\n    - {dep: \"com.google.*\"}\n    - {dep: \"org.apache.*\"}\n";
        List<Finding> fs = analyze(project("pom.xml", POM), policy(yaml));
        assertEquals(List.of("sentinel-comp-not-approved@pom.xml:0"), rules(fs));
        assertTrue(fs.get(0).getTitle().contains("log4j:log4j"));
    }

    @Test
    void pacoteEmbutidoDeExemploDetectaAViolacaoTipica() throws IOException {
        RulePack arq = PackLoader.load(com.sentinel.audit.pack.TestPacks.builtinRoot().resolve("core-architecture"));
        Path proj = project("src/main/java/app/resource/R.java", "package app.resource;\nimport app.repository.Repo;\n@RolesAllowed(\"x\") class R { }\n",
                "pom.xml", POM);

        List<String> ids = analyze(proj, AuditPolicy.defaults(List.of(arq))).stream().map(Finding::getRuleId).distinct().sorted().toList();

        assertTrue(ids.contains("sentinel-arch-layer-resource-repository"), ids.toString());
        assertTrue(ids.contains("sentinel-comp-forbidden"), ids.toString());
        assertTrue(ids.contains("sentinel-comp-min-version"), ids.toString());
        assertTrue(ids.contains("sentinel-arch-required-file"), "projeto de teste não tem README: " + ids);
    }

    private static final String MODULES = """
            modules:
              - id: modulos
                root: com.acme
                no-cycles: true
                public-api: [api, spi]
                severity: high
            """;

    @Test
    void detectaCicloEntreModulos() throws IOException {
        Path proj = project(
                "src/com/acme/pedido/PedidoService.java", "package com.acme.pedido.api;\nimport com.acme.cliente.api.ClienteApi;\nclass A {}\n",
                "src/com/acme/cliente/ClienteService.java", "package com.acme.cliente.api;\nimport com.acme.pedido.api.PedidoApi;\nclass B {}\n",
                "src/com/acme/relatorio/R.java", "package com.acme.relatorio;\nimport com.acme.pedido.api.PedidoApi;\nclass R {}\n");

        List<Finding> fs = analyze(proj, policy(MODULES));

        assertEquals(1, fs.size(), rules(fs).toString());
        assertEquals("sentinel-arch-module-cycle-modulos", fs.get(0).getRuleId());
        assertEquals(Severity.HIGH, fs.get(0).getSeverity());
        assertTrue(fs.get(0).getDescription().contains("cliente") && fs.get(0).getDescription().contains("pedido"));
        assertFalse(fs.get(0).getDescription().contains("relatorio"));
    }

    @Test
    void acessoAoInternoDeOutroModuloEhProibidoMasApiEClasseDaRaizSaoLivres() throws IOException {
        Path proj = project(
                "src/com/acme/pedido/P.java",
                "package com.acme.pedido;\nimport com.acme.cliente.internal.Repo;\nimport com.acme.cliente.api.ClienteApi;\n"
                        + "import com.acme.cliente.ClienteFacade;\nimport com.acme.pedido.internal.Meu;\nimport java.util.List;\nclass P {}\n");

        List<Finding> fs = analyze(proj, policy(MODULES));

        assertEquals(List.of("sentinel-arch-module-internal-modulos@src/com/acme/pedido/P.java:2"), rules(fs));
        assertEquals("import com.acme.cliente.internal.Repo;", fs.get(0).getCodeSnippet());
    }

    @Test
    void semCicloNemAcessoInternoNaoReportaNada() throws IOException {
        Path proj = project(
                "src/com/acme/a/A.java", "package com.acme.a;\nimport com.acme.b.api.B;\nclass A {}\n",
                "src/com/acme/b/B.java", "package com.acme.b.api;\nclass B {}\n");

        assertEquals(0, analyze(proj, policy(MODULES)).size());
    }

    @Test
    void cicloDeTresModulosEReportadoUmaVez() throws IOException {
        Path proj = project(
                "a/A.java", "package com.acme.a;\nimport com.acme.b.X;\nclass A {}\n",
                "b/B.java", "package com.acme.b;\nimport com.acme.c.X;\nclass B {}\n",
                "c/C.java", "package com.acme.c;\nimport com.acme.a.X;\nclass C {}\n");

        List<Finding> fs = analyze(proj, policy(MODULES));

        assertEquals(1, fs.size());
        assertTrue(fs.get(0).getDescription().contains("a") && fs.get(0).getDescription().contains("b") && fs.get(0).getDescription().contains("c"));
    }

    @Test
    void politicaDeModulosInvalidaEhRejeitadaNoCarregamento() throws IOException {
        Path root = PackFixtures.tempRoot();
        Path dir = PackFixtures.pack(root, "arq", "1.0.0", true);
        PackFixtures.write(dir.resolve("architecture.yml"), "modules:\n  - {id: m, no-cycles: true}\n");
        assertThrows(RuntimeException.class, () -> PackLoader.load(dir));
    }

    private static List<String> ruleIds(List<Finding> fs) {
        return fs.stream().map(Finding::getRuleId).distinct().sorted().toList();
    }

    private static AuditPolicy builtin(String pack) {
        return AuditPolicy.defaults(List.of(PackLoader.load(com.sentinel.audit.pack.TestPacks.builtinRoot().resolve(pack))));
    }

    @Test
    void pacoteHexagonalPegaDominioQueConheceAdaptadorEFrameworkMasAceitaNucleoLimpo() throws IOException {
        Path proj = project(
                "src/main/java/app/domain/Pedido.java",
                "package app.domain;\nimport app.adapter.out.PedidoJpa;\nimport jakarta.persistence.Entity;\nimport org.springframework.stereotype.Component;\n@Transactional class Pedido {}\n",
                "src/main/java/app/application/CriarPedido.java",
                "package app.application;\nimport app.domain.Pedido;\nimport app.adapter.out.PedidoJpa;\nimport jakarta.ws.rs.core.Response;\nclass CriarPedido {}\n",
                "src/main/java/app/adapter/in/rest/PedidoResource.java",
                "package app.adapter.in.rest;\nimport app.application.CriarPedido;\nimport app.adapter.out.PedidoJpa;\nclass PedidoResource {}\n",
                "src/main/java/app/adapter/out/PedidoJpa.java",
                "package app.adapter.out;\nimport app.domain.Pedido;\nimport jakarta.persistence.Entity;\nclass PedidoJpa {}\n");

        List<String> ids = ruleIds(analyze(proj, builtin("arq-hexagonal")));

        assertEquals(List.of("sentinel-arch-conv-aplicacao-sem-web", "sentinel-arch-conv-dominio-sem-framework",
                "sentinel-arch-conv-dominio-sem-persistencia", "sentinel-arch-conv-dominio-sem-transacao", "sentinel-arch-layer-adapter-in-adapter-out",
                "sentinel-arch-layer-application-adapter-out", "sentinel-arch-layer-domain-adapter-out"), ids);
    }

    @Test
    void pacoteHexagonalTrataJpaNoDominioComoMediaEPacotesModelComoDominio() throws IOException {
        Path proj = project(
                "src/main/java/app/lending/model/Patron.java",
                "package app.lending.model;\nimport jakarta.persistence.Entity;\nimport app.lending.infrastructure.PatronJpa;\nclass Patron {}\n",
                "src/main/java/app/lending/infrastructure/PatronJpa.java",
                "package app.lending.infrastructure;\nclass PatronJpa {}\n");

        List<Finding> fs = analyze(proj, builtin("arq-hexagonal"));

        assertEquals(List.of("sentinel-arch-conv-dominio-sem-persistencia", "sentinel-arch-layer-domain-adapter-out"), ruleIds(fs));
        assertEquals("medium", fs.stream().filter(f -> f.getRuleId().endsWith("sem-persistencia")).findFirst().orElseThrow()
                .getSeverity().name().toLowerCase(java.util.Locale.ROOT));
    }

    @Test
    void pacoteHexagonalNaoTrataModelDeAdaptadorNemDeAplicacaoComoDominio() throws IOException {
        Path proj = project(
                "src/main/java/app/adapter/out/model/Linha.java",
                "package app.adapter.out.model;\nimport jakarta.persistence.Entity;\nimport app.domain.Pedido;\nclass Linha {}\n",
                "src/main/java/app/domain/Pedido.java", "package app.domain;\nclass Pedido {}\n",
                "src/main/java/app/application/model/Comando.java",
                "package app.application.model;\nimport app.domain.Pedido;\nclass Comando {}\n");

        assertEquals(List.of(), rules(analyze(proj, builtin("arq-hexagonal"))));
    }

    @Test
    void pacoteHexagonalNaoReportaNadaQuandoADependenciaApontaParaDentro() throws IOException {
        Path proj = project(
                "src/main/java/app/domain/Pedido.java", "package app.domain;\nimport java.util.List;\nclass Pedido {}\n",
                "src/main/java/app/domain/PedidoRepository.java", "package app.domain;\ninterface PedidoRepository {}\n",
                "src/main/java/app/application/CriarPedido.java", "package app.application;\nimport app.domain.PedidoRepository;\nclass CriarPedido {}\n",
                "src/main/java/app/adapter/out/PedidoJpa.java", "package app.adapter.out;\nimport app.domain.PedidoRepository;\nimport app.application.CriarPedido;\nclass PedidoJpa {}\n");

        assertEquals(List.of(), rules(analyze(proj, builtin("arq-hexagonal"))));
    }

    @Test
    void pacoteFsdProibeImportarDeCamadaAcimaEFurarAApiPublicaDaFatia() throws IOException {
        Path proj = project(
                "src/entities/usuario/model.ts", "import { Tela } from '@/features/login';\nexport const u = 1;\n",
                "src/features/login/index.ts", "export * from './ui';\nexport { x } from './model';\n",
                "src/pages/home/Home.tsx", "import { Botao } from '@/features/login/ui/Botao';\nimport { Login } from '@/features/login';\n",
                "src/shared/api/pedido.ts", "export function calcularPedido() {}\n");

        List<String> ids = ruleIds(analyze(proj, builtin("arq-frontend-fsd")));

        assertEquals(List.of("sentinel-arch-conv-fatia-sem-import-profundo", "sentinel-arch-conv-shared-sem-regra-de-negocio", "sentinel-arch-layer-entities-features"), ids);
    }

    @Test
    void pacoteFsdAceitaCamadasQueSoImportamDeBaixo() throws IOException {
        Path proj = project(
                "src/pages/home/Home.tsx", "import { Login } from '@/features/login';\nimport { Usuario } from '@/entities/usuario';\n",
                "src/features/login/index.ts", "export { Login } from './ui/Login';\n",
                "src/features/login/ui/Login.tsx", "import { Usuario } from '@/entities/usuario';\nimport { http } from '@/shared/api';\n",
                "src/entities/usuario/index.ts", "export type Usuario = { id: string };\n");

        assertEquals(List.of(), rules(analyze(proj, builtin("arq-frontend-fsd"))));
    }

    @Test
    void pacoteMonolitoModularEstaDesligadoPorPadraoEFuncionaComARaizAjustada() throws IOException {
        RulePack pack = PackLoader.load(com.sentinel.audit.pack.TestPacks.builtinRoot().resolve("arq-monolito-modular"));
        assertFalse(pack.manifest().enabledByDefault());
        Path proj = project(
                "a/A.java", "package com.example.a;\nimport com.example.b.internal.X;\nclass A {}\n",
                "b/B.java", "package com.example.b;\nimport com.example.a.api.Y;\nclass B {}\n");

        List<String> ids = ruleIds(analyze(proj, AuditPolicy.defaults(List.of(pack))));

        assertEquals(List.of("sentinel-arch-module-cycle-modulos", "sentinel-arch-module-internal-modulos"), ids);
    }

    private static final String TS_MODULES = """
            modules:
              - {id: fatias, root: src/features, alias: "@/features", no-cross: true, no-cycles: true, public-api: [index], severity: medium}
            """;

    @Test
    void fatiasIrmasNaoSeImportamEImportProfundoFuraOIndex() throws IOException {
        Path proj = project(
                "src/features/login/ui/Login.tsx", "import { Carrinho } from '@/features/carrinho';\nimport { x } from '../model';\n",
                "src/features/carrinho/index.ts", "export { Carrinho } from './ui/Carrinho';\n",
                "src/features/carrinho/ui/Carrinho.tsx", "import { y } from '../../login/ui/Login';\n",
                "src/pages/Home.tsx", "import { Login } from '@/features/login/ui/Login';\nimport { Carrinho } from '@/features/carrinho';\n");

        List<Finding> fs = analyze(proj, policy(TS_MODULES));

        assertEquals(List.of(
                "sentinel-arch-module-cross-fatias@src/features/carrinho/ui/Carrinho.tsx:1",
                "sentinel-arch-module-cross-fatias@src/features/login/ui/Login.tsx:1",
                "sentinel-arch-module-cycle-fatias@src/features/carrinho/ui/Carrinho.tsx:1"), rules(fs).stream().filter(x -> !x.contains("internal")).toList());
    }

    @Test
    void fatiaImportadaPeloIndexDeOutraCamadaNaoReportaNada() throws IOException {
        Path proj = project(
                "src/features/login/index.ts", "export const a = 1;\n",
                "src/features/login/ui/Login.tsx", "import { a } from '../index';\nimport { b } from './util';\n");

        assertEquals(List.of(), rules(analyze(proj, policy(TS_MODULES))));
    }

    @Test
    void raizDePastasSemAliasEhRejeitada() throws IOException {
        Path root = PackFixtures.tempRoot();
        Path dir = PackFixtures.pack(root, "arq", "1.0.0", true);
        PackFixtures.write(dir.resolve("architecture.yml"), "modules:\n  - {id: m, root: src/features}\n");
        assertThrows(RuntimeException.class, () -> PackLoader.load(dir));
    }

    @Test
    void pacoteFsdPegaFatiaIrmaNaMesmaCamada() throws IOException {
        Path proj = project(
                "src/features/login/index.ts", "import { c } from '@/features/carrinho';\nexport const l = 1;\n",
                "src/features/carrinho/index.ts", "export const c = 1;\n");

        assertEquals(List.of("sentinel-arch-module-cross-fatias-features"), ruleIds(analyze(proj, builtin("arq-frontend-fsd"))));
    }

    @Test
    void pacoteNxPegaUiQueBuscaDadosBibliotecaQueImportaDoAppECicloEntreEscopos() throws IOException {
        Path proj = project(
                "libs/loja/ui-lista/src/lista.component.ts",
                "import { HttpClient } from '@angular/common/http';\nimport { Cart } from '@org/loja/feature-carrinho';\n@Component({standalone: false}) export class L {}\n",
                "libs/loja/util-formato/src/f.ts", "import { app } from '../../../../apps/web/src/main';\n",
                "libs/loja/feature-carrinho/src/c.ts", "import { x } from '@org/estoque/data-access-itens';\n",
                "libs/estoque/data-access-itens/src/d.ts", "import { y } from '@org/loja/util-formato';\n");

        List<String> ids = ruleIds(analyze(proj, builtin("arq-angular-nx")));

        assertEquals(List.of("sentinel-arch-conv-componente-standalone", "sentinel-arch-conv-ui-sem-acesso-a-dados",
                "sentinel-arch-layer-nx-ui-nx-feature", "sentinel-arch-layer-nx-util-nx-app", "sentinel-arch-module-cycle-escopos"), ids);
    }

    @Test
    void pacoteNxAceitaFeatureUsandoUiDataAccessEUtil() throws IOException {
        Path proj = project(
                "libs/loja/feature-carrinho/src/c.ts",
                "import { L } from '@org/loja/ui-lista';\nimport { D } from '@org/loja/data-access-itens';\nimport { f } from '@org/loja/util-formato';\n",
                "libs/loja/data-access-itens/src/d.ts", "import { f } from '@org/loja/util-formato';\n",
                "libs/loja/ui-lista/src/l.ts", "import { f } from '@org/loja/util-formato';\n",
                "apps/web/src/main.ts", "import { C } from '@org/loja/feature-carrinho';\n");

        assertEquals(List.of(), rules(analyze(proj, builtin("arq-angular-nx"))));
    }

    @Test
    void pacoteHexagonalTrataApplicationDomainComoAplicacaoENaoComoDominioPuro() throws IOException {
        // layout do buckpal: o serviço de caso de uso fica em application/domain/service e usa @Transactional
        Path proj = project("src/main/java/app/application/domain/service/SendMoneyService.java",
                "package app.application.domain.service;\nimport jakarta.transaction.Transactional;\n@Transactional\nclass SendMoneyService {}\n");

        assertEquals(List.of(), rules(analyze(proj, builtin("arq-hexagonal"))));
    }

    /** Resumo da orientação que o catálogo global (todos os pacotes embutidos) dá a cada achado. */
    private static List<String> orientacoes(List<Finding> fs) {
        com.sentinel.audit.pack.TestPacks.registry();
        return fs.stream().map(f -> {
            com.sentinel.audit.pack.RemediationDto r = com.sentinel.audit.pack.RemediationCatalog.forFinding(f);
            return f.getRuleId() + " => " + (r == null ? null : r.summary());
        }).toList();
    }

    @Test
    void achadosDeModuloRecebemAOrientacaoDoProprioPacoteComTodosOsPacotesCarregados() throws IOException {
        // Antes, o ciclo do Nx e o do monólito tinham o mesmo id e a mesma chave: valia a orientação do último pacote
        // carregado (Spring Modulith para o Nx) e a orientação Java de 'internal' caía nas fatias do FSD.
        Path nx = project(
                "libs/loja/feature-carrinho/src/c.ts", "import { x } from '@org/estoque/feature-itens';\n",
                "libs/estoque/feature-itens/src/d.ts", "import { y } from '@org/loja/feature-carrinho';\n");
        assertEquals(List.of("sentinel-arch-module-cycle-escopos"), ruleIds(analyze(nx, builtin("arq-angular-nx"))));
        String cicloNx = orientacoes(analyze(nx, builtin("arq-angular-nx"))).get(0);
        assertTrue(cicloNx.contains("escopo") && !cicloNx.contains("evento em vez de chamar o outro módulo"), cicloNx);

        Path java = project(
                "a/A.java", "package com.example.a;\nimport com.example.b.internal.X;\nclass A {}\n",
                "b/B.java", "package com.example.b;\nimport com.example.a.api.Y;\nclass B {}\n");
        List<String> mono = orientacoes(analyze(java, AuditPolicy.defaults(List.of(
                PackLoader.load(com.sentinel.audit.pack.TestPacks.builtinRoot().resolve("arq-monolito-modular")))))).stream().sorted().toList();
        assertEquals(2, mono.size(), mono.toString());
        assertTrue(mono.get(0).startsWith("sentinel-arch-module-cycle-modulos => Quebre o ciclo: publique um evento"), mono.toString());
        assertTrue(mono.get(1).startsWith("sentinel-arch-module-internal-modulos => Use só a API pública do módulo (pacote api/spi/event"), mono.toString());

        Path fsd = project(
                "src/features/login/index.ts", "import { C } from '@/features/carrinho/ui/Carrinho';\nexport const l = 1;\n",
                "src/features/carrinho/index.ts", "export const c = 1;\n");
        List<Finding> fs = analyze(fsd, builtin("arq-frontend-fsd")).stream()
                .filter(f -> f.getRuleId().startsWith("sentinel-arch-module-")).toList();
        assertEquals(List.of("sentinel-arch-module-cross-fatias-features", "sentinel-arch-module-internal-fatias-features"), ruleIds(fs));
        for (String o : orientacoes(fs)) {
            assertTrue(o.contains("Feature-Sliced") || o.contains("index.ts"), o);
            assertFalse(o.contains("api/spi/event"), "orientação Java do monólito caiu na fatia do FSD: " + o);
        }
    }

    @Test
    void pacoteFsdFuncionaEmSubprojetoDeUmMonorepo() throws IOException {
        Path proj = project(
                "exemplos/loja/src/entities/usuario/model.ts", "import { Tela } from '@/features/login';\n",
                "exemplos/loja/src/features/login/index.ts", "export const t = 1;\n");

        assertEquals(List.of("sentinel-arch-layer-entities-features"), ruleIds(analyze(proj, builtin("arq-frontend-fsd"))));
    }

    @Test
    void pacoteHexagonalTrataEntrypointsDentroDeApplicationComoAdaptadorDeEntrada() throws IOException {
        // layout do clean-architecture-example: application/entrypoints/... guarda os endpoints REST
        Path proj = project("application/entrypoints/src/main/java/com/clean/rest/Endpoint.java",
                "package com.clean.entrypoints.rest;\nimport org.springframework.web.bind.annotation.GetMapping;\nclass Endpoint {}\n");

        assertEquals(List.of(), rules(analyze(proj, builtin("arq-hexagonal"))));
    }

    @Test
    void pacoteHexagonalDeixaARaizDeComposicaoConhecerOsAdaptadores() throws IOException {
        Path proj = project("application/configuration/src/main/java/app/configuration/EndpointConfiguration.java",
                "package app.configuration;\nimport app.entrypoints.rest.Endpoint;\nimport app.dataproviders.db.Provider;\nclass EndpointConfiguration {}\n");

        assertEquals(List.of(), rules(analyze(proj, builtin("arq-hexagonal"))));
    }
}
