package com.sentinel.audit.analyzer.structure;

import com.sentinel.audit.analyzer.structure.SourceFiles.Src;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class DependencyCyclesTest {

    @Test
    void achaCicloEntrePacotesJavaEIgnoraImportsDeFora() {
        List<Src> java = List.of(
                new Src("a/A.java", "package com.x.model;\nimport com.x.service.S;\nimport java.util.List;\nclass A {}"),
                new Src("b/S.java", "package com.x.service;\nimport com.x.model.A;\nclass S {}"),
                new Src("c/R.java", "package com.x.repo;\nimport com.x.model.A;\nimport static com.x.model.A.f;\nclass R {}"));

        List<List<String>> cycles = DependencyCycles.javaPackages(java);

        assertEquals(List.of(List.of("com.x.model", "com.x.service")), cycles);
    }

    @Test
    void importCuringaDePacoteDoProjetoCriaArestaEFechaCiclo() {
        List<Src> java = List.of(
                new Src("a/A.java", "package app.a;\nimport app.b.*;\nclass A {}"),
                new Src("b/B.java", "package app.b;\nimport app.a.A;\nclass B {}"));

        assertEquals(List.of(List.of("app.a", "app.b")), DependencyCycles.javaPackages(java));
    }

    @Test
    void cicloSoDeCuringasTambemAparece() {
        List<Src> java = List.of(
                new Src("a/A.java", "package com.x.model;\nimport com.x.service.*;\nclass A {}"),
                new Src("b/S.java", "package com.x.service;\nimport com.x.repo.*;\nclass S {}"),
                new Src("c/R.java", "package com.x.repo;\nimport com.x.model.*;\nclass R {}"));

        assertEquals(List.of(List.of("com.x.model", "com.x.repo", "com.x.service")), DependencyCycles.javaPackages(java));
    }

    @Test
    void curingaDeSubpacoteNaoViraArestaParaOPacotePai() {
        // app.a importa app.b.*; isso não é dependência de "app". Se o curinga subisse para o pai, app.a -> app -> app.a
        // fecharia um ciclo que não existe.
        List<Src> java = List.of(
                new Src("App.java", "package app;\nimport app.a.A;\nclass App {}"),
                new Src("a/A.java", "package app.a;\nimport app.b.*;\nclass A {}"),
                new Src("b/B.java", "package app.b;\nclass B {}"));

        assertTrue(DependencyCycles.javaPackages(java).isEmpty());
    }

    @Test
    void curingaDeBibliotecaOuDePacoteForaDoFonteNaoCriaNo() {
        // com.acme.gerado não está nas fontes (código gerado, outra lib): não vira nó nem sobe para com.acme.
        List<Src> java = List.of(
                new Src("Raiz.java", "package com.acme;\nimport com.acme.api.Api;\nclass Raiz {}"),
                new Src("api/Api.java", "package com.acme.api;\nimport com.acme.gerado.*;\nimport java.util.*;\n"
                        + "import org.springframework.data.repository.*;\nclass Api {}"));

        assertTrue(DependencyCycles.javaPackages(java).isEmpty());
    }

    @Test
    void importStaticCuringaApontaParaOPacoteDaClasse() {
        // import static a.b.C.* importa membros da classe C: a dependência é do pacote a.b, não de um pacote "a.b.C".
        List<Src> java = List.of(
                new Src("m/A.java", "package com.x.model;\nimport static com.x.util.Const.*;\n"
                        + "import static org.junit.jupiter.api.Assertions.*;\nclass A {}"),
                new Src("u/Const.java", "package com.x.util;\nimport com.x.model.A;\nclass Const {}"));

        assertEquals(List.of(List.of("com.x.model", "com.x.util")), DependencyCycles.javaPackages(java));
    }

    @Test
    void importStaticCuringaDeClasseNaRaizDoProjetoNaoInventaCiclo() {
        // import static app.Const.* é a classe app.Const; app não depende de nada, então não há ciclo.
        List<Src> java = List.of(
                new Src("Const.java", "package app;\nclass Const {}"),
                new Src("a/A.java", "package app.a;\nimport static app.Const.*;\nclass A {}"));

        assertTrue(DependencyCycles.javaPackages(java).isEmpty());
    }

    @Test
    void curingaDeClasseAninhadaApontaParaOPacoteDaClasse() {
        // import app.b.Externa.*; importa as classes aninhadas de Externa, que mora em app.b.
        List<Src> java = List.of(
                new Src("a/A.java", "package app.a;\nimport app.b.Externa.*;\nclass A {}"),
                new Src("b/Externa.java", "package app.b;\nimport app.a.A;\nclass Externa {}"));

        assertEquals(List.of(List.of("app.a", "app.b")), DependencyCycles.javaPackages(java));
    }

    @Test
    void semCicloNaoDevolveNada() {
        List<Src> java = List.of(
                new Src("a/A.java", "package com.x.model;\nclass A {}"),
                new Src("b/S.java", "package com.x.service;\nimport com.x.model.A;\nclass S {}"));
        assertTrue(DependencyCycles.javaPackages(java).isEmpty());
    }

    @Test
    void achaCicloEntreArquivosTypeScriptEIgnoraImportType() {
        List<Src> ts = List.of(
                new Src("src/a.ts", "import { b } from './b';\nexport const a = 1;"),
                new Src("src/b.ts", "import { c } from \"./c\";\nexport const b = 1;"),
                new Src("src/c/index.ts", "import type { X } from '../a';\nimport { b } from '../b';\nexport const c = 1;"),
                new Src("src/d.ts", "import { a } from './a';\nexport const d = 1;"));

        assertEquals(List.of(List.of("src/b.ts", "src/c/index.ts")), DependencyCycles.tsFiles(ts));
    }

    @Test
    void entendeImportEmVariasLinhasEIgnoraPacoteDeFora() {
        List<Src> ts = List.of(
                new Src("x.ts", "import {\n  a,\n  b\n} from './y';\nimport React from 'react';"),
                new Src("y.ts", "import { z } from './x';"));
        assertEquals(1, DependencyCycles.tsFiles(ts).size());
    }

    @Test
    void importQueSaiDaRaizNaoQuebra() {
        assertNull(DependencyCycles.resolve("a.ts", "../../fora", java.util.Set.of("a.ts")));
        assertEquals("src/util.ts", DependencyCycles.resolve("src/app/x.ts", "../util", java.util.Set.of("src/util.ts")));
    }

    @Test
    void grafoGrandeNaoEstouraAPilha() {
        java.util.Map<String, java.util.Set<String>> g = new java.util.TreeMap<>();
        int n = 50_000;
        for (int i = 0; i < n; i++) {
            g.put("n" + i, java.util.Set.of("n" + ((i + 1) % n)));
        }
        List<List<String>> comps = DependencyCycles.components(g);
        assertEquals(1, comps.size());
        assertEquals(n, comps.get(0).size());
    }
}
