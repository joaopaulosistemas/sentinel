package com.sentinel.audit.service;

import com.sentinel.audit.analyzer.SastEngine;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Usa o Semgrep real (sem rede: regras locais, métricas desligadas). */
class RulePlaygroundServiceTest {

    private static final String RULE = """
            rules:
              - id: sem-system-exit
                message: "Não encerre a JVM"
                severity: WARNING
                languages: [java]
                pattern: System.exit(...)
            """;

    private static final String CODE = "class A {\n  void f() {\n    System.exit(1);\n  }\n  void g() {\n    System.exit(2);\n  }\n}\n";

    private static RulePlaygroundService service() {
        return new RulePlaygroundService();
    }

    @Test
    void executaARegraDeVerdadeEMostraOQueCasou() {
        RulePlaygroundService.Result r = service().run(RULE, CODE, "java");

        assertTrue(r.valid(), r.errors().toString());
        assertEquals(2, r.matches().size(), r.engineErrors().toString());
        RulePlaygroundService.Match m = r.matches().get(0);
        assertEquals("sem-system-exit", m.ruleId());
        assertEquals(3, m.line());
        assertEquals("WARNING", m.severity());
        assertEquals("Não encerre a JVM", m.message());
        assertEquals("    System.exit(1);", m.snippet());
        assertEquals(List.of(), r.warnings(), "falta de teste não é aviso no laboratório");
    }

    @Test
    void codigoSemOcorrenciaNaoCasaNada() {
        RulePlaygroundService.Result r = service().run(RULE, "class B { void f() { log(); } }", "java");
        assertTrue(r.valid());
        assertEquals(0, r.matches().size());
    }

    @Test
    void regraInvalidaDevolveOsErrosDoCarregadorSemRodarSemgrep() {
        String ruim = RULE.replace("WARNING", "ALTISSIMA").replace("    message: \"Não encerre a JVM\"\n", "");
        RulePlaygroundService.Result r = service().run(ruim, CODE, "java");

        assertFalse(r.valid());
        String all = String.join(" | ", r.errors());
        assertTrue(all.contains("'message' é obrigatório"), all);
        assertTrue(all.contains("'severity' deve ser ERROR, WARNING ou INFO"), all);
        assertEquals(0, r.matches().size());
    }

    @Test
    void yamlMaliciosoNaoInstanciaClasses() {
        RulePlaygroundService.Result r = service().run("x: !!java.lang.ProcessBuilder [[\"touch\", \"/tmp/pg-pwned\"]]\n", CODE, "java");
        assertFalse(r.valid());
        assertFalse(java.nio.file.Files.exists(java.nio.file.Path.of("/tmp/pg-pwned")));
    }

    @Test
    void validaEntradas() {
        RulePlaygroundService s = service();
        assertThrows(IllegalArgumentException.class, () -> s.run("", CODE, "java"));
        assertThrows(IllegalArgumentException.class, () -> s.run(RULE, null, "java"));
        assertThrows(IllegalArgumentException.class, () -> s.run(RULE, CODE, "exe"));
        assertThrows(IllegalArgumentException.class, () -> s.run(RULE, CODE, "../../etc/passwd"));
        assertThrows(IllegalArgumentException.class, () -> s.run("x".repeat(RulePlaygroundService.MAX_RULE_CHARS + 1), CODE, "java"));
        assertThrows(IllegalArgumentException.class, () -> s.run(RULE, "x".repeat(RulePlaygroundService.MAX_CODE_CHARS + 1), "java"));
    }

    @Test
    void semSemgrepDesligadoOuOcupado() {
        RulePlaygroundService semSemgrep = service();
        semSemgrep.pathEnv = "/nada";
        assertThrows(RulePlaygroundService.UnavailableException.class, () -> semSemgrep.run(RULE, CODE, "java"));

        RulePlaygroundService off = service();
        off.enabled = false;
        assertThrows(RulePlaygroundService.UnavailableException.class, () -> off.run(RULE, CODE, "java"));

        RulePlaygroundService busy = service();
        busy.slots.drainPermits();
        assertThrows(RulePlaygroundService.BusyException.class, () -> busy.run(RULE, CODE, "java"));
    }

    @Test
    void liberaAVagaMesmoQuandoARegraEInvalida() {
        RulePlaygroundService s = service();
        for (int i = 0; i < 5; i++) {
            s.run("rules: []\n", CODE, "java");
        }
        assertEquals(2, s.slots.availablePermits());
    }

    // ---- mesma linha de comando da auditoria (SemgrepAnalyzer): opções de análise do motor ----

    private static final Path REGRA = Path.of("/tmp/pg/pack/rules/rule.yml");
    private static final Path ARQUIVO = Path.of("/tmp/pg/src/Code.java");

    @Test
    void comandoComOpengrepLevaTaintIntrafileComoAAuditoria() {
        SastEngine.Engine opengrep = new SastEngine.Engine(Path.of("/usr/bin/opengrep"), true);
        List<String> cmd = RulePlaygroundService.command(opengrep, REGRA, ARQUIVO);

        assertEquals("/usr/bin/opengrep", cmd.get(0));
        assertTrue(cmd.containsAll(opengrep.analysisFlags()), cmd.toString());
        assertTrue(cmd.contains(SastEngine.TAINT_INTRAFILE), cmd.toString());
        assertTrue(cmd.containsAll(opengrep.quietFlags()), cmd.toString());
        assertEquals(ARQUIVO.toString(), cmd.get(cmd.size() - 1), "o alvo continua sendo o último argumento");
        assertTrue(cmd.indexOf(SastEngine.TAINT_INTRAFILE) < cmd.size() - 1);
    }

    @Test
    void comandoComSemgrepNaoLevaTaintIntrafile() {
        SastEngine.Engine semgrep = new SastEngine.Engine(Path.of("/usr/bin/semgrep"), false);
        List<String> cmd = RulePlaygroundService.command(semgrep, REGRA, ARQUIVO);

        assertFalse(cmd.contains(SastEngine.TAINT_INTRAFILE), "o Semgrep recusaria a opção: " + cmd);
        assertTrue(cmd.containsAll(semgrep.quietFlags()), cmd.toString());
        assertEquals(List.of("/usr/bin/semgrep", "--config", REGRA.toString(), "--json", "--quiet",
                "--metrics=off", "--disable-version-check",
                "--no-git-ignore", "--timeout", "5", "--max-memory", "1000", ARQUIVO.toString()), cmd);
    }

    private static final String RULE_TAINT = """
            rules:
              - id: lab-taint-exec
                message: "Parâmetro da requisição chega ao exec"
                severity: ERROR
                languages: [java]
                mode: taint
                pattern-sources:
                  - pattern: (HttpServletRequest $R).getParameter(...)
                pattern-sinks:
                  - pattern: Runtime.getRuntime().exec(...)
            """;

    private static final String CODE_TAINT = """
            import javax.servlet.http.HttpServletRequest;

            public class Code {
                void seguro(HttpServletRequest request) throws Exception {
                    String param = request.getParameter("p");
                    String bar = new Helper().limpo(param);
                    Runtime.getRuntime().exec(bar);
                }

                void vulneravel(HttpServletRequest request) throws Exception {
                    String param = request.getParameter("p");
                    String bar = new Helper().repassa(param);
                    Runtime.getRuntime().exec(bar);
                }

                private class Helper {
                    String limpo(String p) { String g = "constante"; return g; }
                    String repassa(String p) { return "echo " + p; }
                }
            }
            """;

    @Test
    void comOpengrepOLaboratorioSegueOTaintPelosMetodosDoArquivoComoAAuditoria() {
        RulePlaygroundService s = service();
        assumeTrue(SastEngine.find(s.pathEnv).map(SastEngine.Engine::opengrep).orElse(false), "exige o Opengrep");

        RulePlaygroundService.Result r = s.run(RULE_TAINT, CODE_TAINT, "java");

        assertTrue(r.valid(), r.errors().toString());
        assertEquals(List.of(), r.engineErrors());
        // positivo: repassa(param) devolve o parâmetro; negativo: limpo(param) devolve constante (sem a opção, falso positivo)
        assertEquals(List.of(13), r.matches().stream().map(RulePlaygroundService.Match::line).toList());
    }
}
