package com.sentinel.audit.analyzer;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Bibliotecas de terceiros copiadas para o projeto ficam fora do lint e das métricas. */
class VendoredCodeTest {

    @Test
    void reconheceBibliotecasEmbutidas() {
        assertTrue(VendoredCode.isVendoredLibrary("app/src/main/webapp/js/jquery-2.0.3.js"));
        assertTrue(VendoredCode.isVendoredLibrary("web/css/font-awesome.css"));
        assertTrue(VendoredCode.isVendoredLibrary("web/css/patternfly.css"));
        assertTrue(VendoredCode.isVendoredLibrary("web/js/bootstrap.js"));
        assertTrue(VendoredCode.isVendoredLibrary("web/css/bootstrap-theme.css"));
        assertTrue(VendoredCode.isVendoredLibrary("static/app.min.js"));
        assertTrue(VendoredCode.isVendoredLibrary("static\\js\\jquery.min.js"));
        assertTrue(VendoredCode.isVendoredLibrary("www/resources/sap/m/Table-dbg.js"));   // versão de depuração de biblioteca
    }

    @Test
    void reconheceBibliotecasConhecidasEmPastaDeAtivos() {
        assertTrue(VendoredCode.isVendoredLibrary("src/main/webapp/assets/js/run_prettify.js"));
        assertTrue(VendoredCode.isVendoredLibrary("src/main/webapp/js/angular/angular.js"));
        assertTrue(VendoredCode.isVendoredLibrary("src/main/webapp/js/angular/angular-animate.js"));
        assertTrue(VendoredCode.isVendoredLibrary("webapp/js/modernizr-2.6.2.js"));
        assertTrue(VendoredCode.isVendoredLibrary("static/js/handlebars.js"));
        assertTrue(VendoredCode.isVendoredLibrary("public/assets/chart-3.9.1.js"));
    }

    @Test
    void bibliotecaConhecidaForaDePastaDeAtivosOuComNomeDiferenteEDoProjeto() {
        assertFalse(VendoredCode.isVendoredLibrary("src/app/angular.js"));
        assertFalse(VendoredCode.isVendoredLibrary("src/main/java/prettify.js"));
        assertFalse(VendoredCode.isVendoredLibrary("webapp/js/moment-utils.js"));
        assertFalse(VendoredCode.isVendoredLibrary("static/js/charts-pedidos.js"));
        assertFalse(VendoredCode.isVendoredLibrary("static/js/reactor.js"));
    }

    @Test
    void naoConfundeCodigoDoProjeto() {
        assertFalse(VendoredCode.isVendoredLibrary("src/bootstrap.ts"));
        assertFalse(VendoredCode.isVendoredLibrary("src/app/debug.js"));
        assertFalse(VendoredCode.isVendoredLibrary("src/app/bootstrap.js"));
        assertFalse(VendoredCode.isVendoredLibrary("src/main/js/jquery-plugin-pedidos.ts"));
        assertFalse(VendoredCode.isVendoredLibrary("src/main/java/Fontes.java"));
        assertFalse(VendoredCode.isVendoredLibrary("src/styles/tema.css"));
        assertFalse(VendoredCode.isVendoredLibrary(null));
    }

    @Test
    void pastaIgnoradaIncluiBibliotecaEmbutida() {
        assertTrue(ExternalTools.inIgnoredDir("web/js/jquery-2.0.3.js"));
        assertTrue(ExternalTools.inIgnoredDir("node_modules/x/index.js"));
        assertFalse(ExternalTools.inIgnoredDir("web/js/pedidos.js"));
    }

    @Test
    void semgrepExcluiAsMesmasBibliotecas() {
        assertTrue(SemgrepAnalyzer.VENDORED_EXCLUDES.containsAll(
                java.util.List.of("jquery*.js", "font-awesome*.css", "patternfly*.css", "js/bootstrap*.js", "static/plugins")));
    }

    @Test
    void jsOuCssMuitoGrandeEPacoteDeTerceiros() {
        assertTrue(VendoredCode.isOversizedBundle("frontend/src/assets/private/three.js", 853_000));
        assertTrue(VendoredCode.isOversizedBundle("web/estilos/tema.css", 600_000));
        assertTrue(VendoredCode.isOversizedBundle("a/b.MJS", 500_000));
    }

    @Test
    void arquivoGrandeDeOutroTipoOuPequenoNaoEPacote() {
        assertFalse(VendoredCode.isOversizedBundle("src/app/pedidos.js", 20_000));
        assertFalse(VendoredCode.isOversizedBundle("src/app/pedidos.js", 399_999));
        assertFalse(VendoredCode.isOversizedBundle("src/Grande.java", 900_000));
        assertFalse(VendoredCode.isOversizedBundle("src/grande.ts", 900_000));
        assertFalse(VendoredCode.isOversizedBundle(null, 900_000));
    }

    @Test
    void listaPacotesGrandesParaOMotorExcluir(@org.junit.jupiter.api.io.TempDir java.nio.file.Path dir) throws Exception {
        java.nio.file.Path assets = java.nio.file.Files.createDirectories(dir.resolve("front/assets"));
        java.nio.file.Files.write(assets.resolve("three.js"), new byte[450_000]);
        java.nio.file.Files.write(assets.resolve("app.js"), new byte[1_000]);
        assertTrue(VendoredCode.oversizedBundles(dir).contains("front/assets/three.js"));
        assertFalse(VendoredCode.oversizedBundles(dir).contains("front/assets/app.js"));
    }

    @Test
    void jsECssEmPastaDePluginsOuLibsDeAtivosEBibliotecaDeTerceiros() {
        assertTrue(VendoredCode.isVendoredLibrary("src/main/resources/webgoat/static/plugins/bootstrap-wysihtml5/js/wysihtml5-0.3.0.js"));
        assertTrue(VendoredCode.isVendoredLibrary("src/main/resources/webgoat/static/js/libs/ace.js"));
        assertTrue(VendoredCode.isVendoredLibrary("src/main/resources/webgoat/static/css/libs/animate.css"));
        assertTrue(VendoredCode.isVendoredLibrary("public/vendor/x/tema.css"));
        assertTrue(ExternalTools.inIgnoredDir("webapp/plugins/nanoScroller/jquery.nanoscroller.js"));
    }

    @Test
    void pastaPluginsOuLibsForaDeAtivosOuDeOutroTipoNaoEBiblioteca() {
        assertFalse(VendoredCode.isVendoredLibrary("build/plugins/MeuPlugin.java"));
        assertFalse(VendoredCode.isVendoredLibrary("src/plugins/loader.ts"));
        assertFalse(VendoredCode.isVendoredLibrary("src/main/resources/static/js/app/lessons.js"));
        assertFalse(VendoredCode.isVendoredLibrary("src/libs/util.js"));
    }

    @Test
    void cabecalhoDeLicencaComEnderecoIndicaBibliotecaDeTerceiros() {
        assertTrue(VendoredCode.hasThirdPartyBanner("@charset \"UTF-8\";\n\n/*!\nAnimate.css - http://daneden.me/animate\nLicensed under the MIT license\n*/\n.a{}"));
        assertTrue(VendoredCode.hasThirdPartyBanner("/* Asciidoctor default stylesheet | MIT License | https://asciidoctor.org */\nbody{}"));
        assertTrue(VendoredCode.hasThirdPartyBanner("/*! Plugin v1.10.2 | Released under the MIT license */\n(function(){})();"));
        assertTrue(VendoredCode.hasThirdPartyBanner("/**\n * @license Lodash\n */\nvar x;"));
    }

    @Test
    void cabecalhoSemLicencaOuForaDoInicioNaoIndicaTerceiros() {
        assertFalse(VendoredCode.hasThirdPartyBanner("/* ====== Base styles ====== */\nbody{}"));
        assertFalse(VendoredCode.hasThirdPartyBanner("define(['jquery'], function($){});"));
        assertFalse(VendoredCode.hasThirdPartyBanner("/*\nbody{min-width:800px;}\n*/"));
        assertFalse(VendoredCode.hasThirdPartyBanner("function f(){}\n/* MIT License https://x.org */"));
        assertFalse(VendoredCode.hasThirdPartyBanner("/* Copyright Acme. Licensed under MIT. */\nvar a;"));
        assertFalse(VendoredCode.hasThirdPartyBanner((String) null));
    }

    @Test
    void testesDeIntegracaoDoMavenFicamFora() {
        assertTrue(ExternalTools.inIgnoredDir("src/it/java/org/owasp/webgoat/integration/AccessControlIntegrationTest.java"));
        assertTrue(ExternalTools.inIgnoredDir("modulo/src/it/java/A.java"));
        assertTrue(ExternalTools.inIgnoredDir("src/integrationTest/java/A.java"));
        assertTrue(ExternalTools.inIgnoredDir("app/integration-tests/A.java"));
    }

    @Test
    void pastaItQueNaoESrcItNaoESaTeste() {
        assertFalse(ExternalTools.inIgnoredDir("src/main/resources/i18n/it/mensagens.ts"));
        assertFalse(ExternalTools.inIgnoredDir("src/item/Pedido.java"));
        assertFalse(ExternalTools.inIgnoredDir("it/Pedido.java"));
    }

    @Test
    void libEThirdPartyEmAtivosEBibliotecaESaidaDeBuildComHashTambem() {
        assertTrue(VendoredCode.isVendoredLibrary("src/main/resources/static/lib/layui/layui.js"));
        assertTrue(VendoredCode.isVendoredLibrary("src/main/resources/static/lib/ueditor/third-party/highcharts/modules/canvas-tools.js"));
        assertTrue(VendoredCode.isVendoredLibrary("src/main/resources/static/other/infoleak/chunk-0226s3f2.57e3ed6f.js"));
        assertTrue(VendoredCode.isVendoredLibrary("public/js/app.3f2a9c1b.css"));
    }

    @Test
    void libForaDeAtivosOuNomeSemHashNaoEBiblioteca() {
        assertFalse(VendoredCode.isVendoredLibrary("src/lib/util.js"));
        assertFalse(VendoredCode.isVendoredLibrary("src/main/java/lib/Util.java"));
        assertFalse(VendoredCode.isVendoredLibrary("src/app/chunk-loader.js"));
        assertFalse(VendoredCode.isVendoredLibrary("static/js/relatorio.2024.js"));
        assertFalse(VendoredCode.isVendoredLibrary("src/app/main.3f2a9c1b.js"));
    }

    @Test
    void comentarioDeLinhaComLicencaEEnderecoIndicaTerceiros() {
        assertTrue(VendoredCode.hasThirdPartyBanner("// CodeMirror, copyright (c) by Marijn Haverbeke and others\n// Distributed under an MIT license: https://codemirror.net/LICENSE\n\n(function(){})();"));
        assertFalse(VendoredCode.hasThirdPartyBanner("// utilitarios\nfunction f(){}\n// MIT license https://x.org"));
        assertFalse(VendoredCode.hasThirdPartyBanner("// Copyright Acme, MIT\nvar a;"));
    }

    @Test
    void motorExcluiBibliotecasEmbutidasDoDiretorio(@org.junit.jupiter.api.io.TempDir java.nio.file.Path dir) throws Exception {
        java.nio.file.Path lib = java.nio.file.Files.createDirectories(dir.resolve("src/main/resources/static/lib/layui"));
        java.nio.file.Path js = java.nio.file.Files.createDirectories(dir.resolve("src/main/resources/static/js"));
        java.nio.file.Files.writeString(lib.resolve("layui.js"), "var a;");
        java.nio.file.Files.writeString(js.resolve("cm.js"), "// X, copyright\n// MIT license: https://x.org/LICENSE\nvar a;");
        java.nio.file.Files.writeString(js.resolve("pedidos.js"), "var a;");
        java.util.List<String> v = VendoredCode.vendoredFiles(dir);
        assertTrue(v.contains("src/main/resources/static/lib/layui/layui.js"));
        assertTrue(v.contains("src/main/resources/static/js/cm.js"));
        assertFalse(v.contains("src/main/resources/static/js/pedidos.js"));
    }

    @Test
    void cabecalhoPadraoDaFundacaoApacheIndicaTerceiros() {
        String asf = "/*\n* Licensed to the Apache Software Foundation (ASF) under one\n* or more contributor license agreements.  See the NOTICE file\n* distributed with this work for additional information\n* regarding copyright ownership.  The ASF licenses this file\n* to you under the Apache License, Version 2.0 (the\n* \"License\"); you may not use this file except in compliance\n* with the License.  You may obtain a copy of the License at\n*\n*   http://www.apache.org/licenses/LICENSE-2.0\n*/\n(function(){})();";
        assertTrue(VendoredCode.hasThirdPartyBanner(asf));
        assertFalse(VendoredCode.hasThirdPartyBanner("/* Meu sistema interno. Licensed to Acme. */\nvar a;"));
    }

    @Test
    void pacoteOtimizadoComUmPrefacioCurtoAntesDoBannerPreservadoETerceiros() {
        String bundle = "window[\"sap-ui-optimized\"] = true;\ntry {\n/*!\n * SAP UI development toolkit\n * (c) Copyright 2009-2015 SAP SE\n"
                + " * Licensed under the Apache License, Version 2.0 - see LICENSE.txt.\n */\nif(1){}";
        assertTrue(VendoredCode.hasThirdPartyBanner(bundle));
        assertFalse(VendoredCode.hasThirdPartyBanner("x".repeat(300) + "\n/*! MIT license https://x.org/lib */"));
    }

    @Test
    void cabecalhoApachePadraoDoProprioProjetoNaoIndicaTerceiros() {
        String proprio = "/*  Copyright 2015 SAP SE\n *\n * Licensed under the Apache License, Version 2.0 (the \"License\");\n"
                + " * you may not use this file except in compliance with the License.\n *     http://www.apache.org/licenses/LICENSE-2.0\n */\nfunction f(){}";
        assertFalse(VendoredCode.hasThirdPartyBanner(proprio));
        assertFalse(VendoredCode.hasThirdPartyBanner("/* Copyright Acme. GPL, see https://www.gnu.org/licenses/gpl-3.0.html */\nvar a;"));
    }

    @Test
    void muitasBibliotecasViramExclusaoPorPastaParaNaoEstourarOLimiteDoMotor(@org.junit.jupiter.api.io.TempDir java.nio.file.Path dir) throws Exception {
        java.nio.file.Path lib = java.nio.file.Files.createDirectories(dir.resolve("static/lib/grande"));
        for (int i = 0; i < 350; i++) {
            java.nio.file.Files.writeString(lib.resolve("m" + i + ".min.js"), "var a;");
        }
        java.nio.file.Path js = java.nio.file.Files.createDirectories(dir.resolve("static/js"));
        java.nio.file.Files.writeString(js.resolve("q.min.js"), "var a;");
        java.nio.file.Files.writeString(js.resolve("pedidos.js"), "var a;");
        java.util.List<String> v = VendoredCode.vendoredFiles(dir);
        assertTrue(v.size() <= VendoredCode.MAX_VENDORED_EXCLUDES);
        assertTrue(v.contains("static/lib/grande"));
        assertFalse(v.contains("static/lib/grande/m1.min.js"));
        assertTrue(v.contains("static/js/q.min.js"));        // pasta mista: segue por arquivo
        assertFalse(v.contains("static/js"));
    }

    @Test
    void arquivoMinificadoSemMinNoNomeETerceirosMasCodigoNormalNao(@org.junit.jupiter.api.io.TempDir java.nio.file.Path dir) throws Exception {
        java.nio.file.Files.writeString(dir.resolve("lib.js"), "/*\n * ! lib\n */\nsap.ui.define([],function(){" + "var a=1;".repeat(300) + "});");
        java.nio.file.Files.writeString(dir.resolve("pedidos.js"), "function f(){\n  return 1;\n}\n".repeat(200));
        assertTrue(VendoredCode.hasThirdPartyBanner(dir.resolve("lib.js")));
        assertFalse(VendoredCode.hasThirdPartyBanner(dir.resolve("pedidos.js")));
        assertFalse(VendoredCode.looksMinified("function f(){\n  return 1;\n}\n"));
        assertFalse(VendoredCode.looksMinified(null));
    }
}
