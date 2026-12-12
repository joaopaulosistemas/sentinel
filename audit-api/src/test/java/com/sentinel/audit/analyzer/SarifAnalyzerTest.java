package com.sentinel.audit.analyzer;

import com.sentinel.audit.model.AuditRun;
import com.sentinel.audit.model.Category;
import com.sentinel.audit.model.Finding;
import com.sentinel.audit.model.Severity;
import com.sentinel.audit.pack.AuditPolicy;
import com.sentinel.audit.pack.PackFixtures;
import com.sentinel.audit.pack.PackLoader;
import com.sentinel.audit.pack.RulePack;
import com.sentinel.audit.pack.RuleSide;
import com.sentinel.audit.pack.SystemTuning;
import com.sentinel.audit.pack.ToolSpec;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class SarifAnalyzerTest {

    private static final Path PROJ = Path.of("/proj");

    private static AuditRun run() {
        AuditRun r = new AuditRun();
        r.setId(1L);
        return r;
    }

    private static String fixture() throws IOException {
        try (InputStream in = SarifAnalyzerTest.class.getResourceAsStream("/lint/semgrep-real.sarif")) {
            assertNotNull(in, "fixture ausente");
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static ToolSpec spec(String id, String input, List<String> cmd, Map<String, Severity> map) {
        return new ToolSpec(id, id, cmd, input, Category.QUALITY, map, 30, false, List.of(), RuleSide.COMMON);
    }

    @Test
    void leOSarifRealDoSemgrep() throws Exception {
        List<Finding> fs = new SarifAnalyzer().parse(fixture(), spec("ext", "*.sarif", null, Map.of()), PROJ, run());

        assertEquals(4, fs.size());
        for (Finding f : fs) {
            assertTrue(f.getRuleId().startsWith("ext-"), f.getRuleId());
            assertNotNull(f.getFilePath());
            assertFalse(f.getFilePath().startsWith("/"), "caminho relativo: " + f.getFilePath());
            assertTrue(f.getLineNumber() > 0);
            assertNotNull(f.getTitle());
            assertEquals("ext", f.getToolSource());
            assertEquals(Category.QUALITY, f.getCategory());
        }
    }

    @Test
    void leOSarifRealDoJoernComOCaminhoEntreArquivos() throws Exception {
        String sarif;
        try (InputStream in = SarifAnalyzerTest.class.getResourceAsStream("/lint/joern-real.sarif")) {
            assertNotNull(in, "fixture ausente");
            sarif = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        ToolSpec joern = new ToolSpec("joern-taint", "Joern (taint entre arquivos)", null, "*.sarif", Category.SECURITY,
                Map.of("error", Severity.HIGH), 30, false, List.of(), RuleSide.BACK);

        List<Finding> fs = new SarifAnalyzer().parse(sarif, joern, PROJ, run());

        assertEquals(1, fs.size());
        Finding f = fs.get(0);
        assertEquals("joern-taint-sqli-entre-arquivos", f.getRuleId());
        assertEquals(Category.SECURITY, f.getCategory());
        assertEquals(Severity.HIGH, f.getSeverity());
        assertEquals("src/main/java/demo/UserRepository.java", f.getFilePath());
        assertTrue(f.getLineNumber() > 0);
        assertTrue(f.getDescription().contains("UserController.java"), "o caminho do dado aparece na mensagem");
        assertTrue(f.getDescription().contains("UserService.java"));
    }

    @Test
    void severidadeVemDoMapaDoPacoteDepoisDoNivelDaRegra() throws Exception {
        String sarif = fixture();
        List<Finding> padrao = new SarifAnalyzer().parse(sarif, spec("ext", "*", null, Map.of()), PROJ, run());
        List<Finding> mapeado = new SarifAnalyzer().parse(sarif, spec("ext", "*", null,
                Map.of("warning", Severity.CRITICAL, "error", Severity.CRITICAL, "note", Severity.CRITICAL)), PROJ, run());

        assertTrue(padrao.stream().anyMatch(f -> f.getSeverity() != Severity.CRITICAL), "sem mapa usa o padrão por nível");
        assertTrue(mapeado.stream().allMatch(f -> f.getSeverity() == Severity.CRITICAL));
    }

    @Test
    void securitySeverityTemPrioridadeSobreONivel() throws Exception {
        String sarif = """
                {"runs":[{"tool":{"driver":{"rules":[
                  {"id":"R1","properties":{"security-severity":"9.5"}},
                  {"id":"R2","properties":{"security-severity":"7.5"}},
                  {"id":"R3","properties":{"security-severity":"5.0"}},
                  {"id":"R4","properties":{"security-severity":"2.0"}},
                  {"id":"R5","defaultConfiguration":{"level":"error"}}]}},
                 "results":[
                  {"ruleId":"R1","level":"note","message":{"text":"a"},"locations":[{"physicalLocation":{"artifactLocation":{"uri":"A.java"},"region":{"startLine":3}}}]},
                  {"ruleId":"R2","message":{"text":"b"}},
                  {"ruleId":"R3","message":{"text":"c"}},
                  {"ruleId":"R4","message":{"text":"d"}},
                  {"ruleId":"R5","message":{"text":"e"}},
                  {"ruleId":"R6","level":"none","message":{"text":"f"}}]}]}
                """;
        List<Finding> fs = new SarifAnalyzer().parse(sarif, spec("t", "*", null, Map.of()), PROJ, run());

        assertEquals(List.of(Severity.CRITICAL, Severity.HIGH, Severity.MEDIUM, Severity.LOW, Severity.HIGH, Severity.INFO),
                fs.stream().map(Finding::getSeverity).toList());
        assertEquals("A.java", fs.get(0).getFilePath());
        assertEquals(3, fs.get(0).getLineNumber());
    }

    @Test
    void caminhosEmFormatoDeUriViramRelativosAoProjeto() {
        String abs = PROJ.toAbsolutePath().toString();
        for (String uri : List.of("file://" + abs + "/src/A.java", "file:" + abs + "/src/A.java", abs + "/src/A.java", "src/A.java")) {
            String sarif = "{\"runs\":[{\"tool\":{\"driver\":{\"rules\":[]}},\"results\":[{\"ruleId\":\"R\",\"message\":{\"text\":\"m\"},"
                    + "\"locations\":[{\"physicalLocation\":{\"artifactLocation\":{\"uri\":\"" + uri + "\"},\"region\":{\"startLine\":2}}}]}]}]}";
            List<Finding> fs = new SarifAnalyzer().parse(sarif, spec("t", "*", null, Map.of()), PROJ.toAbsolutePath(), run());
            assertEquals(java.nio.file.Path.of("src", "A.java").toString(), fs.get(0).getFilePath(), uri);
        }
    }

    @Test
    void ignoraSuprimidosSemIdEJsonInvalido() {
        String sarif = """
                {"runs":[{"results":[
                  {"ruleId":"A","message":{"text":"x"},"suppressions":[{"kind":"inSource"}]},
                  {"message":{"text":"sem id"}},
                  {"ruleId":"B","message":{"text":"ok"}}]}]}
                """;
        SarifAnalyzer a = new SarifAnalyzer();
        ToolSpec s = spec("t", "*", null, Map.of());

        assertEquals(List.of("t-B"), a.parse(sarif, s, PROJ, run()).stream().map(Finding::getRuleId).toList());
        assertEquals(List.of(), a.parse("{isso não é json", s, PROJ, run()));
        assertEquals(List.of(), a.parse("", s, PROJ, run()));
        assertEquals(List.of(), a.parse(null, s, PROJ, run()));
    }

    @Test
    void limitaOTotalDeResultadosPorFerramenta() {
        StringBuilder sb = new StringBuilder("{\"runs\":[{\"results\":[");
        for (int i = 0; i < 1500; i++) {
            sb.append(i > 0 ? "," : "").append("{\"ruleId\":\"R").append(i).append("\",\"message\":{\"text\":\"m\"}}");
        }
        sb.append("]}]}");
        assertEquals(1000, new SarifAnalyzer().parse(sb.toString(), spec("t", "*", null, Map.of()), PROJ, run()).size());
    }

    // ------------------------------------------------------------------ resultados que a spec SARIF não trata como falha

    private static List<String> ids(String results) {
        String sarif = "{\"runs\":[{\"results\":[" + results + "]}]}";
        return new SarifAnalyzer().parse(sarif, spec("t", "*", null, Map.of()), PROJ, run())
                .stream().map(Finding::getRuleId).toList();
    }

    @Test
    void resultadoSemKindContaComoFalha() {
        assertEquals(List.of("t-A", "t-B"), ids("""
                {"ruleId":"A","message":{"text":"x"}},
                {"ruleId":"B","kind":"fail","message":{"text":"y"}}"""));
    }

    @Test
    void kindDiferenteDeFailNaoViraFinding() {
        for (String kind : List.of("pass", "notApplicable", "informational", "open", "review")) {
            assertEquals(List.of("t-OK"), ids("{\"ruleId\":\"X\",\"kind\":\"" + kind + "\",\"message\":{\"text\":\"x\"}},"
                    + "{\"ruleId\":\"OK\",\"message\":{\"text\":\"y\"}}"), kind);
        }
    }

    @Test
    void levelNoneSemKindContinuaViraInfo() {
        // level "none" não é kind: só o kind decide se é falha. Sem kind, segue como hoje (INFO).
        String sarif = "{\"runs\":[{\"results\":[{\"ruleId\":\"N\",\"level\":\"none\",\"message\":{\"text\":\"n\"}}]}]}";
        List<Finding> fs = new SarifAnalyzer().parse(sarif, spec("t", "*", null, Map.of()), PROJ, run());
        assertEquals(1, fs.size());
        assertEquals(Severity.INFO, fs.get(0).getSeverity());
    }

    @Test
    void baselineStateAbsentNaoViraFinding() {
        assertEquals(List.of("t-N", "t-U", "t-S", "t-SemEstado"), ids("""
                {"ruleId":"Corrigido","baselineState":"absent","message":{"text":"x"}},
                {"ruleId":"N","baselineState":"new","message":{"text":"x"}},
                {"ruleId":"U","baselineState":"unchanged","message":{"text":"x"}},
                {"ruleId":"S","baselineState":"updated","message":{"text":"x"}},
                {"ruleId":"SemEstado","message":{"text":"x"}}"""));
    }

    @Test
    void suppressionsSoSuprimeQuandoAceitaOuSemStatus() {
        assertEquals(List.of("t-Rejeitada", "t-EmRevisao", "t-Vazia", "t-SemSupressao"), ids("""
                {"ruleId":"Aceita","message":{"text":"x"},"suppressions":[{"kind":"inSource","status":"accepted"}]},
                {"ruleId":"SemStatus","message":{"text":"x"},"suppressions":[{"kind":"inSource"}]},
                {"ruleId":"Rejeitada","message":{"text":"x"},"suppressions":[{"kind":"external","status":"rejected"}]},
                {"ruleId":"EmRevisao","message":{"text":"x"},"suppressions":[{"kind":"external","status":"underReview"}]},
                {"ruleId":"Vazia","message":{"text":"x"},"suppressions":[]},
                {"ruleId":"SemSupressao","message":{"text":"x"}}"""));
    }

    @Test
    void umaSupressaoAceitaBastaMesmoComOutraRejeitada() {
        assertEquals(List.of(), ids("""
                {"ruleId":"M","message":{"text":"x"},"suppressions":[{"status":"rejected"},{"status":"accepted"}]}"""));
    }

    // ------------------------------------------------------------------ pacote + modo input

    private static AuditPolicy policyWithTools(String toolsYaml) throws IOException {
        Path root = PackFixtures.tempRoot();
        Path dir = PackFixtures.pack(root, "ferramentas", "1.0.0", true);
        PackFixtures.write(dir.resolve("tools/t.yml"), toolsYaml);
        RulePack p = PackLoader.load(dir);
        return AuditPolicy.defaults(List.of(p));
    }

    @Test
    void modoInputLeArquivosDoProjetoEIgnoraPastasIgnoradas() throws Exception {
        Path proj = Files.createTempDirectory("proj").toRealPath();
        Files.createDirectories(proj.resolve("reports"));
        Files.writeString(proj.resolve("reports/a.sarif"), fixture());
        Files.createDirectories(proj.resolve("node_modules/x"));
        Files.writeString(proj.resolve("node_modules/x/b.sarif"), fixture());
        Files.writeString(proj.resolve("reports/ignorar.txt"), fixture());

        AuditPolicy pol = policyWithTools("- id: ci\n  input: \"reports/*.sarif\"\n");
        AnalyzerResult r = new SarifAnalyzer().analyze(proj, run(), pol);

        assertEquals(4, r.findings().size(), "só reports/a.sarif");
        assertEquals("SARIF", r.analyzerName());
    }

    @Test
    void semPoliticaOuSemFerramentasNaoFazNada() throws Exception {
        Path proj = Files.createTempDirectory("proj").toRealPath();
        assertEquals(0, new SarifAnalyzer().analyze(proj, run()).findings().size());
        assertEquals(0, new SarifAnalyzer().analyze(proj, run(), AuditPolicy.defaults(List.of())).findings().size());
    }

    @Test
    void arquivoSarifQuebradoNaoDerrubaAsOutrasFontes() throws Exception {
        Path proj = Files.createTempDirectory("proj").toRealPath();
        Files.writeString(proj.resolve("quebrado.sarif"), "{{{");
        Files.writeString(proj.resolve("bom.sarif"), fixture());
        AuditPolicy pol = policyWithTools("- id: ci\n  input: \"*.sarif\"\n");
        assertEquals(4, new SarifAnalyzer().analyze(proj, run(), pol).findings().size());
    }

    // ------------------------------------------------------------------ modo command

    private Path fakeTool(Path dir) throws IOException {
        Path exe = dir.resolve("fake-sarif");
        // grava o SARIF no caminho recebido como último argumento
        Files.writeString(exe, "#!/bin/sh\ncp \"" + writeFixture(dir) + "\" \"$1\"\n");
        assertTrue(exe.toFile().setExecutable(true));
        return exe;
    }

    private Path writeFixture(Path dir) throws IOException {
        Path f = dir.resolve("saida.sarif");
        Files.writeString(f, fixture());
        return f;
    }

    @Test
    void modoCommandSoRodaComAutorizacaoEExecutaSemShell() throws Exception {
        Path bin = Files.createTempDirectory("bin").toRealPath();
        Path exe = fakeTool(bin);
        Path proj = Files.createTempDirectory("proj").toRealPath();
        AuditPolicy pol = policyWithTools("- id: ext\n  command: [\"" + exe + "\", \"{output}\"]\n");

        SarifAnalyzer bloqueado = new SarifAnalyzer();
        assertEquals(0, bloqueado.analyze(proj, run(), pol).findings().size(), "allow-tools desligado por padrão");

        SarifAnalyzer liberado = new SarifAnalyzer();
        liberado.allowTools = true;
        assertEquals(4, liberado.analyze(proj, run(), pol).findings().size());
    }

    @Test
    void oResumoDizQuaisFerramentasRodaramEQuaisFicaramDeFora() throws Exception {
        Path bin = Files.createTempDirectory("bin").toRealPath();
        Path exe = fakeTool(bin);
        Path proj = Files.createTempDirectory("proj").toRealPath();
        AuditPolicy pol = policyWithTools("- id: roda\n  name: Ferramenta A\n  command: [\"" + exe + "\", \"{output}\"]\n"
                + "- id: some\n  name: Ferramenta B\n  command: [ferramenta-que-nao-existe, \"{output}\"]\n");

        SarifAnalyzer liberado = new SarifAnalyzer();
        liberado.allowTools = true;
        liberado.pathEnv = "/nada";
        AnalyzerResult r = liberado.analyze(proj, run(), pol);
        assertTrue(r.hasInfo());
        assertFalse(r.partial(), "o resumo não muda o status do analisador");
        assertTrue(r.infoNote().contains("Rodaram: Ferramenta A"), r.infoNote());
        assertTrue(r.infoNote().contains("4 achados"), r.infoNote());
        assertTrue(r.infoNote().contains("Não instaladas: Ferramenta B"), r.infoNote());

        AnalyzerResult bloqueado = new SarifAnalyzer().analyze(proj, run(), pol);
        assertTrue(bloqueado.infoNote().contains("Sem permissão para executar programas: Ferramenta A, Ferramenta B"), bloqueado.infoNote());
    }

    @Test
    void oJoernTemFraseProprianoResumo() throws Exception {
        Path bin = Files.createTempDirectory("bin").toRealPath();
        Path exe = fakeTool(bin);
        Path proj = Files.createTempDirectory("proj").toRealPath();

        AuditPolicy rodou = policyWithTools("- id: joern-taint\n  name: Joern (taint entre arquivos)\n  command: [\"" + exe + "\", \"{output}\"]\n"
                + "- id: outra\n  name: Ferramenta B\n  command: [ferramenta-que-nao-existe, \"{output}\"]\n");
        SarifAnalyzer liberado = new SarifAnalyzer();
        liberado.allowTools = true;
        liberado.pathEnv = "/nada";
        String nota = liberado.analyze(proj, run(), rodou).infoNote();
        assertTrue(nota.startsWith("Joern (taint entre arquivos): ativo, rodou em"), "o Joern vem primeiro: " + nota);
        assertTrue(nota.contains("Não instaladas: Ferramenta B"), nota);
        assertFalse(nota.contains("Rodaram: Joern"), "o Joern não repete na lista geral: " + nota);

        AuditPolicy ausente = policyWithTools("- id: joern-taint\n  name: Joern (taint entre arquivos)\n  command: [ferramenta-que-nao-existe, \"{output}\"]\n");
        String semJoern = liberado.analyze(proj, run(), ausente).infoNote();
        assertEquals("Joern (taint entre arquivos): não instalado nesta imagem. Construa com WITH_JOERN=true para ligar.", semJoern);

        String bloqueado = new SarifAnalyzer().analyze(proj, run(), ausente).infoNote();
        assertTrue(bloqueado.startsWith("Joern (taint entre arquivos): sem permissão"), bloqueado);
    }

    @Test
    void semOPacoteDeFerramentasOJoernAparecePorDesligado() throws Exception {
        Path proj = Files.createTempDirectory("proj").toRealPath();
        AuditPolicy semMarket = policyWithTools("- id: ext\n  name: Ferramenta A\n  input: \"*.sarif\"\n");
        String nota = new SarifAnalyzer().analyze(proj, run(), semMarket).infoNote();
        assertEquals("Joern (taint entre arquivos): desligado neste sistema (o pacote market-tools está fora do perfil ou desligado nos ajustes).", nota);
    }

    @Test
    void semFerramentaDeComandoNaoHaResumo() throws Exception {
        Path proj = Files.createTempDirectory("proj").toRealPath();
        assertFalse(new SarifAnalyzer().analyze(proj, run(), AuditPolicy.defaults(List.of())).hasInfo());
    }

    @Test
    void executavelInexistenteOuQueNaoGeraArquivoEIgnorado() throws Exception {
        Path proj = Files.createTempDirectory("proj").toRealPath();
        SarifAnalyzer a = new SarifAnalyzer();
        a.allowTools = true;
        a.pathEnv = "/nada";

        AuditPolicy semExe = policyWithTools("- id: xx\n  command: [ferramenta-que-nao-existe, \"{output}\"]\n");
        assertEquals(0, a.analyze(proj, run(), semExe).findings().size());

        AuditPolicy vazio = policyWithTools("- id: yy\n  command: [\"/bin/true\", \"{output}\"]\n");
        assertEquals(0, a.analyze(proj, run(), vazio).findings().size(), "terminou sem escrever SARIF");
    }

    @Test
    void metacaracteresNoProjetoNaoViramComandos() throws Exception {
        Path base = Files.createTempDirectory("proj").toRealPath();
        Path proj = Files.createDirectories(base.resolve("a;touch pwned"));
        Path bin = Files.createTempDirectory("bin").toRealPath();
        Files.writeString(bin.resolve("t"), "#!/bin/sh\necho \"$1\" > \"$2\"\n");
        bin.resolve("t").toFile().setExecutable(true);
        AuditPolicy pol = policyWithTools("- id: zz\n  command: [\"" + bin.resolve("t") + "\", \"{project}\", \"{output}\"]\n");

        SarifAnalyzer a = new SarifAnalyzer();
        a.allowTools = true;
        a.analyze(proj, run(), pol);

        assertFalse(Files.exists(base.resolve("pwned")) || Files.exists(proj.resolve("pwned")), "sem shell, sem injeção");
    }

    // ------------------------------------------------------------------ stdout, applies-to, {files}, pacote confiável

    @Test
    void modoStdoutCapturaOSarifImpressoPelaFerramenta() throws Exception {
        Path bin = Files.createTempDirectory("bin").toRealPath();
        Path exe = bin.resolve("imprime");
        Files.writeString(exe, "#!/bin/sh\ncat \"" + writeFixture(bin) + "\"\n");
        exe.toFile().setExecutable(true);
        Path proj = Files.createTempDirectory("proj").toRealPath();
        AuditPolicy pol = policyWithTools("- id: pr\n  stdout: true\n  command: [\"" + exe + "\"]\n");

        SarifAnalyzer a = new SarifAnalyzer();
        a.allowTools = true;
        assertEquals(4, a.analyze(proj, run(), pol).findings().size());
    }

    @Test
    void appliesToSoRodaQuandoOProjetoTemOTipoDeArquivo() throws Exception {
        Path bin = Files.createTempDirectory("bin").toRealPath();
        Path marca = bin.resolve("rodou");
        Path exe = bin.resolve("marca");
        Files.writeString(exe, "#!/bin/sh\necho \"$@\" > \"" + marca + "\"\ncp \"" + writeFixture(bin) + "\" \"$1\"\n");
        exe.toFile().setExecutable(true);
        AuditPolicy pol = policyWithTools("- id: so-py\n  applies-to: [\"**/*.py\"]\n  command: [\"" + exe + "\", \"{output}\"]\n");
        SarifAnalyzer a = new SarifAnalyzer();
        a.allowTools = true;

        Path semPy = Files.createTempDirectory("proj").toRealPath();
        Files.writeString(semPy.resolve("a.js"), "1");
        assertEquals(0, a.analyze(semPy, run(), pol).findings().size());
        assertFalse(Files.exists(marca), "nem chegou a executar");

        Path comPy = Files.createTempDirectory("proj").toRealPath();
        Files.writeString(comPy.resolve("app.py"), "1");
        assertEquals(4, a.analyze(comPy, run(), pol).findings().size());
        assertTrue(Files.exists(marca));
    }

    @Test
    void filesViramArgumentosRelativosSemNomesQueSeriamOpcoes() throws Exception {
        Path bin = Files.createTempDirectory("bin").toRealPath();
        Path marca = bin.resolve("args");
        Path exe = bin.resolve("lista");
        Files.writeString(exe, "#!/bin/sh\nprintf '%s\\n' \"$@\" > \"" + marca + "\"\ncat \"" + writeFixture(bin) + "\"\n");
        exe.toFile().setExecutable(true);
        AuditPolicy pol = policyWithTools("- id: ls\n  stdout: true\n  applies-to: [\"**/Dockerfile\", \"**/*.yaml\"]\n"
                + "  command: [\"" + exe + "\", \"{files}\"]\n");
        Path proj = Files.createTempDirectory("proj").toRealPath();
        Files.createDirectories(proj.resolve("svc/node_modules"));
        Files.writeString(proj.resolve("Dockerfile"), "FROM x");
        Files.writeString(proj.resolve("svc/Dockerfile"), "FROM y");
        Files.writeString(proj.resolve("svc/node_modules/Dockerfile"), "FROM z");
        Files.writeString(proj.resolve("-evil.yaml"), "x: 1");
        Files.writeString(proj.resolve("ok.yaml"), "x: 1");
        SarifAnalyzer a = new SarifAnalyzer();
        a.allowTools = true;

        a.analyze(proj, run(), pol);

        assertEquals(List.of("Dockerfile", "ok.yaml", "svc/Dockerfile"), Files.readAllLines(marca),
                "zero pastas casa, node_modules fica de fora e '-evil.yaml' nunca vira opção");
    }

    @Test
    void globComDoisAsterisksNoMeioCasaZeroPastas() throws Exception {
        Path proj = Files.createTempDirectory("proj").toRealPath();
        Files.createDirectories(proj.resolve("k8s"));
        Files.createDirectories(proj.resolve("a/k8s/sub"));
        Files.writeString(proj.resolve("k8s/pod.yaml"), "x");
        Files.writeString(proj.resolve("a/k8s/sub/deep.yaml"), "x");
        Files.writeString(proj.resolve("other.yaml"), "x");

        assertEquals(List.of("a/k8s/sub/deep.yaml", "k8s/pod.yaml"),
                SarifAnalyzer.matchingFiles(proj, List.of("**/k8s/**/*.yaml")));
    }

    @Test
    void pacoteConfiavelRodaSemAllowToolsMasOutroNao() throws Exception {
        Path bin = Files.createTempDirectory("bin").toRealPath();
        Path exe = fakeTool(bin);
        Path proj = Files.createTempDirectory("proj").toRealPath();
        AuditPolicy pol = policyWithTools("- id: ext\n  command: [\"" + exe + "\", \"{output}\"]\n");

        assertEquals(0, new SarifAnalyzer().analyze(proj, run(), pol).findings().size());
        assertEquals(0, new SarifAnalyzer().analyze(proj, run(), pol.withTrustedToolPacks(java.util.Set.of("outro-pacote")))
                .findings().size(), "confiança é por id de pacote");
        assertEquals(4, new SarifAnalyzer().analyze(proj, run(), pol.withTrustedToolPacks(java.util.Set.of("ferramentas")))
                .findings().size());
    }

    private static String sarifEm(String... caminhos) {
        StringBuilder r = new StringBuilder();
        for (String c : caminhos) {
            r.append(r.length() == 0 ? "" : ",").append("{\"ruleId\":\"dup\",\"level\":\"warning\",\"message\":{\"text\":\"repetido\"},"
                    + "\"locations\":[{\"physicalLocation\":{\"artifactLocation\":{\"uri\":\"" + c + "\"},\"region\":{\"startLine\":3}}}]}");
        }
        return "{\"runs\":[{\"tool\":{\"driver\":{\"name\":\"x\",\"rules\":[]}},\"results\":[" + r + "]}]}";
    }

    @Test
    void achadoDeQualidadeEmTesteDeIntegracaoOuPastaIgnoradaNaoEntra() {
        String sarif = sarifEm("src/main/java/A.java", "src/it/java/B.java", "src/test/java/C.java", "node_modules/x/D.js");
        List<Finding> fs = new SarifAnalyzer().parse(sarif, spec("jscpd", "*", null, Map.of()), PROJ, run());
        assertEquals(1, fs.size());
        assertEquals("src/main/java/A.java", fs.get(0).getFilePath());
    }

    @Test
    void achadoDeSegurancaEmTesteContinua() {
        ToolSpec seguranca = new ToolSpec("sec", "sec", null, "*", Category.SECURITY, Map.of(), 30, false, List.of(), RuleSide.COMMON);
        List<Finding> fs = new SarifAnalyzer().parse(sarifEm("src/it/java/B.java"), seguranca, PROJ, run());
        assertEquals(1, fs.size());
    }

    private static AuditPolicy comLadoDesligado(AuditPolicy base, String... lados) {
        return base.withTuning(new SystemTuning(Map.of(), Map.of(), Set.of(), Set.of(), Set.of(), Set.of(), Set.of(lados)), base.packs());
    }

    @Test
    void ferramentaDeLadoDesligadoNaoRodaEOResumoDizPorque() throws Exception {
        Path proj = Files.createTempDirectory("proj").toRealPath();
        Files.createDirectories(proj.resolve("reports"));
        Files.writeString(proj.resolve("reports/a.sarif"), fixture());
        AuditPolicy base = policyWithTools("- id: tela\n  name: Ferramenta Front\n  side: front\n  input: \"reports/*.sarif\"\n"
                + "- id: servidor\n  name: Ferramenta Back\n  side: back\n  input: \"reports/*.sarif\"\n");

        AnalyzerResult completo = new SarifAnalyzer().analyze(proj, run(), base);
        AnalyzerResult semFront = new SarifAnalyzer().analyze(proj, run(), comLadoDesligado(base, "front"));

        assertTrue(completo.findings().size() > semFront.findings().size(), "a ferramenta do front deixou de ler");
        assertFalse(semFront.findings().isEmpty(), "a do back continua");
        assertTrue(semFront.infoNote().contains("Desligadas pelo escopo do sistema: Ferramenta Front "
                + "(lado front-end desligado no escopo deste sistema)"), semFront.infoNote());
        assertFalse(semFront.infoNote().contains("Ferramenta Back"), semFront.infoNote());
        assertTrue(completo.infoNote() == null || !completo.infoNote().contains("Desligadas pelo escopo"));
    }

    @Test
    void ferramentaComumRodaComQualquerLadoDesligado() throws Exception {
        Path proj = Files.createTempDirectory("proj").toRealPath();
        Files.createDirectories(proj.resolve("reports"));
        Files.writeString(proj.resolve("reports/a.sarif"), fixture());
        AuditPolicy base = policyWithTools("- id: banco\n  name: Ferramenta Comum\n  side: common\n  input: \"reports/*.sarif\"\n");

        int esperado = new SarifAnalyzer().analyze(proj, run(), base).findings().size();

        assertEquals(esperado, new SarifAnalyzer().analyze(proj, run(), comLadoDesligado(base, "front")).findings().size());
        assertEquals(esperado, new SarifAnalyzer().analyze(proj, run(), comLadoDesligado(base, "back")).findings().size());
    }

    // ---- cveId com o CWE do SARIF (L-036) ----

    private static List<Finding> parseSimples(String sarif) {
        return new SarifAnalyzer().parse(sarif, spec("t", "*", null, Map.of()), PROJ, run());
    }

    private static String sarifComRegra(String rule, String resultExtra) {
        return "{\"runs\":[{\"tool\":{\"driver\":{\"rules\":[" + rule + "]}},\"results\":[{\"ruleId\":\"R1\"," + resultExtra
                + "\"message\":{\"text\":\"m\"},\"locations\":[{\"physicalLocation\":{\"artifactLocation\":{\"uri\":\"A.java\"},"
                + "\"region\":{\"startLine\":3}}}]}]}]}";
    }

    @Test
    void joernPreencheOCveIdComOCweDaTag() throws Exception {
        String sarif;
        try (InputStream in = SarifAnalyzerTest.class.getResourceAsStream("/lint/joern-real.sarif")) {
            assertNotNull(in, "fixture ausente");
            sarif = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        ToolSpec joern = new ToolSpec("joern-taint", "Joern (taint entre arquivos)", null, "*.sarif", Category.SECURITY,
                Map.of("error", Severity.HIGH), 30, false, List.of(), RuleSide.BACK);

        List<Finding> fs = new SarifAnalyzer().parse(sarif, joern, PROJ, run());

        assertEquals(1, fs.size());
        assertEquals("CWE-89", fs.get(0).getCveId());
        // a regra de comando do mesmo arquivo carrega CWE-78: o resultado pode apontar para ela
        String comoCmdi = sarif.replace("\"ruleId\": \"sqli-entre-arquivos\"", "\"ruleId\": \"cmdi-entre-arquivos\"");
        assertEquals("CWE-78", new SarifAnalyzer().parse(comoCmdi, joern, PROJ, run()).get(0).getCveId());
    }

    @Test
    void semgrepSarifPreencheOCweSoOndeARegraTemTag() throws Exception {
        List<Finding> fs = parseSimples(fixture());

        assertEquals(4, fs.size());
        Finding frouxa = fs.stream().filter(f -> f.getRuleId().endsWith("sentinel-ts-igualdade-frouxa")).findFirst().orElseThrow();
        assertEquals("CWE-1025", frouxa.getCveId(), "tag 'CWE-1025: texto' vira só CWE-1025");
        for (Finding f : fs) {
            if (f != frouxa) {
                assertNull(f.getCveId(), "regra sem tag de CWE segue com cveId nulo: " + f.getRuleId());
            }
        }
    }

    @Test
    void tagDoCodeQLComZeroAEsquerdaViraCweSemZeros() {
        String rule = "{\"id\":\"R1\",\"properties\":{\"tags\":[\"security\",\"external/cwe/cwe-089\",\"external/cwe/cwe-564\"]}}";

        assertEquals("CWE-89", parseSimples(sarifComRegra(rule, "")).get(0).getCveId());
    }

    @Test
    void tagComTextoELetrasMinusculasTambemFunciona() {
        assertEquals("CWE-400", parseSimples(sarifComRegra(
                "{\"id\":\"R1\",\"properties\":{\"tags\":[\"CWE-400: Uncontrolled Resource Consumption\"]}}", "")).get(0).getCveId());
        assertEquals("CWE-79", parseSimples(sarifComRegra(
                "{\"id\":\"R1\",\"properties\":{\"tags\":[\"cwe-079\"]}}", "")).get(0).getCveId());
    }

    @Test
    void relationshipsDaRegraComTaxonomiaCweDaoOCwe() {
        String comComponente = "{\"id\":\"R1\",\"relationships\":[{\"target\":{\"id\":\"022\",\"toolComponent\":{\"name\":\"CWE\"}},"
                + "\"kinds\":[\"relevant\"]}]}";
        String comPrefixo = "{\"id\":\"R1\",\"relationships\":[{\"target\":{\"id\":\"CWE-502\"}}]}";

        assertEquals("CWE-22", parseSimples(sarifComRegra(comComponente, "")).get(0).getCveId());
        assertEquals("CWE-502", parseSimples(sarifComRegra(comPrefixo, "")).get(0).getCveId());
    }

    @Test
    void taxaDoResultadoTemPrioridadeSobreATagDaRegra() {
        String rule = "{\"id\":\"R1\",\"properties\":{\"tags\":[\"CWE-89\"]}}";
        String taxa = "\"taxa\":[{\"id\":\"79\",\"toolComponent\":{\"name\":\"CWE\"}}],";

        assertEquals("CWE-79", parseSimples(sarifComRegra(rule, taxa)).get(0).getCveId());
        assertEquals("CWE-79", parseSimples(sarifComRegra("{\"id\":\"R1\"}", taxa)).get(0).getCveId());
    }

    @Test
    void semCweOCveIdContinuaNulo() {
        assertNull(parseSimples(sarifComRegra("{\"id\":\"R1\",\"properties\":{\"tags\":[\"security\",\"maintainability\"]}}", "")).get(0).getCveId());
        assertNull(parseSimples(sarifComRegra("{\"id\":\"R1\"}", "")).get(0).getCveId());
        assertNull(parseSimples("{\"runs\":[{\"tool\":{\"driver\":{}},\"results\":[{\"ruleId\":\"X\",\"message\":{\"text\":\"m\"}}]}]}").get(0).getCveId(),
                "regra desconhecida do resultado");
    }

    @Test
    void entradasQueNaoSaoCweNaoViramCveId() {
        // número solto em taxonomia que não é CWE, "cwe" sem número, palavra que só termina em cwe e CWE-0
        String taxaOutra = "\"taxa\":[{\"id\":\"42\",\"toolComponent\":{\"name\":\"OWASP\"}}],";
        String rule = "{\"id\":\"R1\",\"properties\":{\"tags\":[\"cwe\",\"owaspcwe-89\",\"CWE-000\",\"cwe-top-25\"]}}";

        assertNull(parseSimples(sarifComRegra(rule, taxaOutra)).get(0).getCveId());
    }

    @Test
    void cveIdDoSarifAlimentaConfiancaERemediacao() {
        Finding f = parseSimples(sarifComRegra("{\"id\":\"R1\",\"properties\":{\"tags\":[\"external/cwe/cwe-089\"]}}", "")).get(0);
        Finding semCwe = parseSimples(sarifComRegra("{\"id\":\"R1\"}", "")).get(0);

        assertEquals("CWE-89", f.getCveId());
        assertEquals("https://cwe.mitre.org/data/definitions/89.html", com.sentinel.audit.pack.RemediationCatalog.forFinding(f).references().get(0));
        assertNull(com.sentinel.audit.pack.RemediationCatalog.forFinding(semCwe), "sem CWE e sem regra do catálogo não há orientação");
    }

    // ---- passos do codeFlow como evidência (L-038) ----

    private static String passo(String uri, int linha, String texto) {
        return "{\"location\":{\"physicalLocation\":{\"artifactLocation\":{\"uri\":\"" + uri + "\"},\"region\":{\"startLine\":"
                + linha + "}},\"message\":{\"text\":\"" + texto + "\"}}}";
    }

    private static String codeFlow(int passos, String texto) {
        StringBuilder locs = new StringBuilder();
        for (int i = 1; i <= passos; i++) {
            locs.append(i > 1 ? "," : "").append(passo("src/F" + i + ".java", 100 + i, texto + i));
        }
        return "\"codeFlows\":[{\"threadFlows\":[{\"locations\":[" + locs + "]}]}],";
    }

    @Test
    void passosDoCodeFlowDoJoernAparecemNaDescricaoComArquivoELinha() throws Exception {
        String sarif;
        try (InputStream in = SarifAnalyzerTest.class.getResourceAsStream("/lint/joern-real.sarif")) {
            assertNotNull(in, "fixture ausente");
            sarif = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        ToolSpec joern = new ToolSpec("joern-taint", "Joern (taint entre arquivos)", null, "*.sarif", Category.SECURITY,
                Map.of("error", Severity.HIGH), 30, false, List.of(), RuleSide.BACK);

        String d = new SarifAnalyzer().parse(sarif, joern, PROJ, run()).get(0).getDescription();

        assertTrue(d.contains("src/main/java/demo/UserController.java:12"), d);
        assertTrue(d.contains("@RequestParam String name"), d);
        assertTrue(d.contains("src/main/java/demo/UserController.java:13"), d);
        assertTrue(d.contains("src/main/java/demo/UserService.java:9"), d);
        assertTrue(d.contains("src/main/java/demo/UserService.java:10"), d);
        assertTrue(d.contains("name.trim()"), d);
        assertTrue(d.contains("src/main/java/demo/UserRepository.java:11"), d);
        assertTrue(d.indexOf(":12") < d.indexOf("UserRepository.java:11"), "passos na ordem do fluxo");
        assertTrue(d.contains("Use parâmetros (?)"), "a mensagem original continua na frente");
    }

    @Test
    void descricaoTemNoMaximoDezPassosEOLimiteDeDoisMilCaracteresNaoEstoura() {
        String d = parseSimples(sarifComRegra("{\"id\":\"R1\"}", codeFlow(14, "passo"))).get(0).getDescription();

        assertTrue(d.contains("src/F10.java:110"), d);
        assertFalse(d.contains("src/F11.java"), "só os 10 primeiros passos: " + d);
        String longo = "x".repeat(300);
        String grande = parseSimples(sarifComRegra("{\"id\":\"R1\"}", codeFlow(10, longo))).get(0).getDescription();
        assertTrue(grande.length() <= 2000, "limite da coluna: " + grande.length());
        assertTrue(grande.startsWith("m"), "a mensagem não é cortada pela evidência");
    }

    @Test
    void semCodeFlowADescricaoNaoMudaEPassoSemLinhaOuSemTextoNaoQuebra() {
        assertEquals("m", parseSimples(sarifComRegra("{\"id\":\"R1\"}", "")).get(0).getDescription());
        String estranho = "\"codeFlows\":[{\"threadFlows\":[{\"locations\":[{\"location\":{}},"
                + "{\"location\":{\"physicalLocation\":{\"artifactLocation\":{\"uri\":\"B.java\"}}}}]}]}],";
        String d = parseSimples(sarifComRegra("{\"id\":\"R1\"}", estranho)).get(0).getDescription();
        assertTrue(d.startsWith("m"), d);
        assertFalse(d.contains("null"), d);
    }

    @Test
    void snippetEDescricaoLongosSaoCortadosNaColuna() throws Exception {
        String longo = "x".repeat(5000);
        String sarif = "{\"runs\":[{\"tool\":{\"driver\":{\"rules\":[]}},\"results\":[{\"ruleId\":\"R1\","
                + "\"message\":{\"text\":\"a\"},\"locations\":[{\"physicalLocation\":{\"artifactLocation\":{\"uri\":\"A.java\"},"
                + "\"region\":{\"startLine\":3,\"snippet\":{\"text\":\"" + longo + "\"}}}}]}]}]}";
        List<Finding> fs = new SarifAnalyzer().parse(sarif, spec("t", "*", null, Map.of()), PROJ, run());

        String snippet = fs.get(0).getCodeSnippet();
        assertTrue(snippet.length() <= 2000, "tamanho: " + snippet.length());
        assertTrue(snippet.endsWith("..."));
    }


    // ---- regra em tool.extensions, ruleIndex e URI com percent-encoding (L-061) ----

    private static String resultado(String referencia, String uri) {
        return "{" + referencia + "\"message\":{\"text\":\"m\"},\"locations\":[{\"physicalLocation\":"
                + "{\"artifactLocation\":{\"uri\":\"" + uri + "\"},\"region\":{\"startLine\":3}}}]}";
    }

    @Test
    void regraEmToolExtensionsReferenciadaPorToolComponentIndexDaCweESeveridade() {
        String regraSql = "{\"id\":\"java/sql-injection\",\"helpUri\":\"https://exemplo/sqli\","
                + "\"properties\":{\"tags\":[\"external/cwe/cwe-089\"],\"security-severity\":\"9.8\"}}";
        String sarif = "{\"runs\":[{\"tool\":{\"driver\":{\"name\":\"CodeQL\",\"rules\":[]},"
                + "\"extensions\":[{\"name\":\"codeql/java-queries\",\"rules\":[" + regraSql + "]}]},"
                + "\"results\":[" + resultado("\"rule\":{\"id\":\"java/sql-injection\",\"index\":0,"
                + "\"toolComponent\":{\"index\":0}},", "src/A.java") + "]}]}";

        List<Finding> fs = parseSimples(sarif);

        assertEquals(1, fs.size());
        assertEquals("CWE-89", fs.get(0).getCveId());
        assertEquals(Severity.CRITICAL, fs.get(0).getSeverity());
        assertTrue(fs.get(0).getDescription().contains("https://exemplo/sqli"), fs.get(0).getDescription());
    }

    @Test
    void indiceDoToolComponentEscolheAExtensaoCertaMesmoComIdRepetido() {
        String fraca = "{\"id\":\"R\",\"properties\":{\"tags\":[\"CWE-1\"]}}";
        String forte = "{\"id\":\"R\",\"properties\":{\"tags\":[\"CWE-78\"]}}";
        String sarif = "{\"runs\":[{\"tool\":{\"driver\":{\"rules\":[" + fraca + "]},"
                + "\"extensions\":[{\"rules\":[" + fraca + "]},{\"rules\":[" + forte + "]}]},"
                + "\"results\":[" + resultado("\"ruleId\":\"R\",\"rule\":{\"index\":0,\"toolComponent\":{\"index\":1}},",
                "A.java") + "]}]}";

        assertEquals("CWE-78", parseSimples(sarif).get(0).getCveId());
    }

    @Test
    void resultadoSoComRuleIndexUsaARegraDoDriver() {
        String sarif = "{\"runs\":[{\"tool\":{\"driver\":{\"rules\":[{\"id\":\"R0\","
                + "\"properties\":{\"tags\":[\"CWE-79\"]}},{\"id\":\"R1\"}]}},"
                + "\"results\":[" + resultado("\"ruleIndex\":0,", "A.java") + "]}]}";

        List<Finding> fs = parseSimples(sarif);

        assertEquals(1, fs.size());
        assertEquals("t-R0", fs.get(0).getRuleId());
        assertEquals("CWE-79", fs.get(0).getCveId());
    }

    @Test
    void ruleIndexForaDaListaSemRuleIdContinuaDescartado() {
        String sarif = "{\"runs\":[{\"tool\":{\"driver\":{\"rules\":[{\"id\":\"R0\"}]}},"
                + "\"results\":[" + resultado("\"ruleIndex\":5,", "A.java") + "]}]}";

        assertTrue(parseSimples(sarif).isEmpty());
    }

    @Test
    void uriComPercentEncodingViraCaminhoDecodificado() {
        String sarif = "{\"runs\":[{\"tool\":{\"driver\":{\"rules\":[]}},\"results\":["
                + resultado("\"ruleId\":\"R\",", "src/main/java/Caf%C3%A9.java") + ","
                + resultado("\"ruleId\":\"R\",", "src/Meu%20Arquivo+1.java") + "]}]}";

        List<Finding> fs = parseSimples(sarif);

        assertTrue(fs.get(0).getFilePath().endsWith("Café.java"), fs.get(0).getFilePath());
        assertTrue(fs.get(1).getFilePath().endsWith("Meu Arquivo+1.java"), "'+' não vira espaço: " + fs.get(1).getFilePath());
    }

    @Test
    void uriComPercentInvalidoFicaComoVeio() {
        String sarif = "{\"runs\":[{\"tool\":{\"driver\":{\"rules\":[]}},\"results\":["
                + resultado("\"ruleId\":\"R\",", "src/100%.java") + "]}]}";

        assertTrue(parseSimples(sarif).get(0).getFilePath().endsWith("100%.java"));
    }
}
