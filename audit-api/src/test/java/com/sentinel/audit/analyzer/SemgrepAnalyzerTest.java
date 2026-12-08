package com.sentinel.audit.analyzer;

import com.sentinel.audit.config.JsonMappers;
import tools.jackson.databind.ObjectMapper;
import com.sentinel.audit.model.AuditRun;
import com.sentinel.audit.model.Category;
import com.sentinel.audit.model.Finding;
import com.sentinel.audit.model.Severity;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Testes da interpretação da saída JSON do Semgrep (sem precisar do Semgrep instalado).
 */
class SemgrepAnalyzerTest {

    private final SemgrepAnalyzer analyzer = new SemgrepAnalyzer();
    private final ObjectMapper mapper = JsonMappers.padrao();

    private static final String JSON = """
            {"results":[
              {"check_id":"java.lang.security.audit.sqli","path":"/work/proj/src/Dao.java",
               "start":{"line":42},
               "extra":{"message":"SQL injection","severity":"ERROR","lines":"requires login",
                        "metadata":{"cwe":"CWE-89: Improper Neutralization of Special Elements used in an SQL Command ('SQL Injection')",
                                    "category":"security"}}},
              {"check_id":"sentinel-god-object","path":"src/Big.java","start":{"line":1},
               "extra":{"message":"God object","severity":"WARNING","lines":"class Big {",
                        "metadata":{"cwe":["CWE-1048: Excessive Coupling"],"category":"quality"}}}
            ]}
            """;

    @Test
    void deveInterpretarResultadosEExtrairCweCurto() {
        List<Finding> findings = analyzer.parseSemgrepOutput(JSON, Path.of("/work/proj"), new AuditRun());
        assertEquals(2, findings.size());

        Finding sqli = findings.get(0);
        assertEquals("CWE-89", sqli.getCveId());               // cabe na coluna de 50 caracteres
        assertEquals(Severity.HIGH, sqli.getSeverity());
        assertEquals(Category.SECURITY, sqli.getCategory());
        assertEquals("src/Dao.java", sqli.getFilePath());      // caminho relativo ao projeto
        assertNull(sqli.getCodeSnippet());                     // "requires login" não é código

        Finding god = findings.get(1);
        assertEquals("CWE-1048", god.getCveId());              // cwe em formato de lista
        assertEquals(Severity.MEDIUM, god.getSeverity());
        assertEquals(Category.QUALITY, god.getCategory());
        assertEquals("class Big {", god.getCodeSnippet());
    }

    @Test
    void comandoDoOpengrepLigaOTaintEntreMetodosDoMesmoArquivo(@TempDir Path projeto) {
        List<String> cmd = SemgrepAnalyzer.buildCommand(
                new SastEngine.Engine(Path.of("/opt/opengrep"), true), projeto, List.of("/regras"));
        assertTrue(cmd.contains("--taint-intrafile"), cmd.toString());
        assertEquals(projeto.toString(), cmd.get(cmd.size() - 1), "a pasta analisada continua sendo o último argumento");
    }

    @Test
    void comandoDoSemgrepNaoRecebeTaintIntrafile(@TempDir Path projeto) {
        List<String> cmd = SemgrepAnalyzer.buildCommand(
                new SastEngine.Engine(Path.of("/usr/bin/semgrep"), false), projeto, List.of("/regras"));
        assertFalse(cmd.contains("--taint-intrafile"), cmd.toString());
    }

    @Test
    void saidaInvalidaNaoLancaExcecao() {
        assertTrue(analyzer.parseSemgrepOutput("not json at all", Path.of("/x"), new AuditRun()).isEmpty());
        assertTrue(analyzer.parseSemgrepOutput("", Path.of("/x"), new AuditRun()).isEmpty());
    }

    @Test
    void extractCweTrataFormatosVariados() throws Exception {
        assertEquals("CWE-79", SemgrepAnalyzer.extractCwe(mapper.readTree("\"cwe-79: XSS\"")));
        assertEquals("CWE-22", SemgrepAnalyzer.extractCwe(mapper.readTree("[\"CWE-22: Path\",\"CWE-23\"]")));
        assertNull(SemgrepAnalyzer.extractCwe(mapper.readTree("[]")));
        assertNull(SemgrepAnalyzer.extractCwe(mapper.readTree("{}")));
    }

    @Test
    void categoriaDeArquiteturaEObservabilidadeVemDosMetadadosDaRegra() {
        String json = """
                {"results":[
                  {"check_id":"sentinel-java-service-locator","path":"A.java","start":{"line":3},
                   "extra":{"message":"m","severity":"INFO","lines":"x","metadata":{"category":"architecture"}}},
                  {"check_id":"regra-x","path":"B.java","start":{"line":4},
                   "extra":{"message":"m","severity":"INFO","lines":"x","metadata":{"category":"observability"}}},
                  {"check_id":"sentinel-java-print-stack-trace","path":"C.java","start":{"line":5},
                   "extra":{"message":"m","severity":"INFO","lines":"x","metadata":{"category":"quality"}}}
                ]}
                """;
        List<Finding> f = analyzer.parseSemgrepOutput(json, Path.of("/p"), new AuditRun());
        assertEquals(Category.ARCHITECTURE, f.get(0).getCategory());
        assertEquals(Category.OBSERVABILITY, f.get(1).getCategory());
        assertEquals(Category.QUALITY, f.get(2).getCategory());
        assertEquals(Severity.LOW, f.get(0).getSeverity());     // INFO do Semgrep = LOW
    }

    @Test
    void categoriaDeclaradaVenceAsPalavrasDoIdDaRegra() {
        // Regras de qualidade/confiabilidade cujo id contém "sql"/"injection" não podem pesar em Segurança.
        String json = """
                {"results":[
                  {"check_id":"sentinel-sqlnorma-indice-fora-do-padrao","path":"A.sql","start":{"line":1},
                   "extra":{"message":"m","severity":"WARNING","lines":"x","metadata":{"category":"quality"}}},
                  {"check_id":"sentinel-too-many-injections","path":"B.java","start":{"line":1},
                   "extra":{"message":"m","severity":"WARNING","lines":"x","metadata":{"category":"quality"}}},
                  {"check_id":"sentinel-sql-delete-sem-where","path":"C.java","start":{"line":1},
                   "extra":{"message":"m","severity":"ERROR","lines":"x","metadata":{"category":"reliability"}}},
                  {"check_id":"sentinel-spring-show-sql","path":"D.yml","start":{"line":1},
                   "extra":{"message":"m","severity":"INFO","lines":"x","metadata":{"category":"quality"}}}
                ]}
                """;
        List<Finding> f = analyzer.parseSemgrepOutput(json, Path.of("/p"), new AuditRun());
        assertEquals(4, f.size());
        for (Finding finding : f) {
            assertEquals(Category.QUALITY, finding.getCategory(), finding.getRuleId());
        }
    }

    @Test
    void semCategoriaDeclaradaAindaUsaPalavrasDoIdParaSeguranca() {
        String json = """
                {"results":[
                  {"check_id":"externa.sql-injection","path":"A.java","start":{"line":1},
                   "extra":{"message":"m","severity":"ERROR","lines":"x","metadata":{}}},
                  {"check_id":"externa.estilo","path":"B.java","start":{"line":1},
                   "extra":{"message":"m","severity":"INFO","lines":"x","metadata":{}}}
                ]}
                """;
        List<Finding> f = analyzer.parseSemgrepOutput(json, Path.of("/p"), new AuditRun());
        assertEquals(Category.SECURITY, f.get(0).getCategory());
        assertEquals(Category.QUALITY, f.get(1).getCategory());
    }

    @Test
    void categoriaDesconhecidaCaiNoFallbackPorId() {
        String json = """
                {"results":[
                  {"check_id":"externa.xss-refletido","path":"A.java","start":{"line":1},
                   "extra":{"message":"m","severity":"ERROR","lines":"x","metadata":{"category":"correctness"}}}
                ]}
                """;
        List<Finding> f = analyzer.parseSemgrepOutput(json, Path.of("/p"), new AuditRun());
        assertEquals(Category.SECURITY, f.get(0).getCategory());
    }

    @Test
    void ignoraBibliotecasDeTerceirosEArquivosGerados() {
        assertTrue(SemgrepAnalyzer.VENDORED_EXCLUDES.containsAll(
                List.of("node_modules", "vendor", "libs", "*.min.js", "coverage", "lcov-report", "htmlcov")));
    }

    @Test
    void linhasEMensagemLongasSaoCortadasNaColuna() {
        String longo = "y".repeat(5000);
        String json = "{\"results\":[{\"check_id\":\"r\",\"path\":\"a.js\",\"start\":{\"line\":1},"
                + "\"extra\":{\"message\":\"" + longo + "\",\"severity\":\"WARNING\",\"lines\":\"" + longo + "\",\"metadata\":{}}}]}";
        Finding f = analyzer.parseSemgrepOutput(json, Path.of("/work/proj"), new AuditRun()).get(0);

        assertTrue(f.getCodeSnippet().length() <= 2000, "snippet: " + f.getCodeSnippet().length());
        assertTrue(f.getCodeSnippet().endsWith("..."));
        assertTrue(f.getDescription().length() <= 2000, "descricao: " + f.getDescription().length());
        assertTrue(f.getDescription().endsWith("..."));
    }
}
