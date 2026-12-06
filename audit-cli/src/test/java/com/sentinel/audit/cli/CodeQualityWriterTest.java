package com.sentinel.audit.cli;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class CodeQualityWriterTest {

    private static final ObjectMapper M = new ObjectMapper();

    private static final String FINDINGS = """
            [
              {"ruleId":"sentinel-sql-injection","severity":"HIGH","category":"SECURITY","title":"SQL Injection",
               "description":"Use PreparedStatement","filePath":".\\\\src\\\\Dao.java","lineNumber":42,"fingerprint":"abc123"},
              {"ruleId":"sentinel-sql-injection","severity":"HIGH","category":"SECURITY","title":"SQL Injection",
               "filePath":"src/Other.java","lineNumber":0},
              {"ruleId":null,"severity":"LOW","category":"QUALITY","title":"Sem regra","filePath":""}
            ]""";

    private static JsonNode report(String findings) throws Exception {
        return M.readTree(CodeQualityWriter.write(M.readTree(findings)));
    }

    /** Fingerprints do relatório como conjunto: a ordem dos achados nunca entra na comparação. */
    private static Set<String> fingerprints(JsonNode report) {
        Set<String> out = new HashSet<>();
        report.forEach(i -> out.add(i.path("fingerprint").asText()));
        return out;
    }

    @Test
    void cadaAchadoViraUmaIssueComOsCamposDoGitLab() throws Exception {
        JsonNode r = report(FINDINGS);

        assertTrue(r.isArray());
        assertEquals(3, r.size());
        for (JsonNode issue : r) {
            for (String campo : new String[]{"description", "check_name", "fingerprint", "severity", "location"}) {
                assertFalse(issue.path(campo).isMissingNode(), "falta " + campo + " em " + issue);
            }
            assertTrue(issue.path("location").path("lines").path("begin").asInt() >= 1);
        }
        JsonNode first = null;
        for (JsonNode issue : r) {
            if (issue.path("location").path("path").asText().equals("src/Dao.java")) {
                first = issue;
            }
        }
        assertNotNull(first, "caminho normalizado (sem ./ e com barras normais)");
        assertEquals("sentinel-sql-injection", first.path("check_name").asText());
        assertEquals("critical", first.path("severity").asText());
        assertEquals(42, first.path("location").path("lines").path("begin").asInt());
        assertEquals("SQL Injection — Use PreparedStatement", first.path("description").asText());
        assertEquals(64, first.path("fingerprint").asText().length());
    }

    @Test
    void semLinhaSemArquivoESemRegraTemValoresPadraoValidos() throws Exception {
        JsonNode r = report("[{\"severity\":\"LOW\",\"category\":\"QUALITY\",\"title\":\"Sem regra\",\"filePath\":\"\"}]");

        JsonNode issue = r.get(0);
        assertEquals("sentinel-audit-quality", issue.path("check_name").asText());
        assertEquals(".", issue.path("location").path("path").asText());
        assertEquals(1, issue.path("location").path("lines").path("begin").asInt());
        assertEquals("minor", issue.path("severity").asText());
        assertEquals("Sem regra", issue.path("description").asText());
    }

    @Test
    void severidadesFicamNoVocabularioDoGitLab() {
        Set<String> validas = Set.of("info", "minor", "major", "critical", "blocker");
        for (String s : new String[]{"CRITICAL", "HIGH", "MEDIUM", "LOW", "INFO", "desconhecida", ""}) {
            assertTrue(validas.contains(CodeQualityWriter.severity(s)), s);
        }
        assertEquals("blocker", CodeQualityWriter.severity("CRITICAL"));
        assertEquals("critical", CodeQualityWriter.severity("HIGH"));
        assertEquals("major", CodeQualityWriter.severity("MEDIUM"));
        assertEquals("minor", CodeQualityWriter.severity("LOW"));
        assertEquals("info", CodeQualityWriter.severity("INFO"));
        assertEquals("major", CodeQualityWriter.severity("desconhecida"));
    }

    @Test
    void listaVaziaGeraArrayVazioValido() throws Exception {
        JsonNode r = report("[]");
        assertTrue(r.isArray());
        assertEquals(0, r.size());
        assertEquals(0, M.readTree(CodeQualityWriter.write(null)).size());
    }

    @Test
    void caracteresEspeciaisSobrevivemAoJson() throws Exception {
        String titulo = "Injeção \"aspas\" <b>&</b> \\ barra\ttab ç 日本 🔥";
        String json = M.writeValueAsString(java.util.List.of(java.util.Map.of(
                "ruleId", "r\"1", "severity", "HIGH", "title", titulo, "description", "linha1\nlinha2",
                "filePath", "src/pa sta/Ação.java", "lineNumber", 3)));

        String saida = CodeQualityWriter.write(M.readTree(json));
        JsonNode issue = M.readTree(saida).get(0);   // é JSON válido mesmo com aspas, barra, controle e emoji

        assertEquals(titulo + " — linha1\nlinha2", issue.path("description").asText());
        assertEquals("r\"1", issue.path("check_name").asText());
        assertEquals("src/pa sta/Ação.java", issue.path("location").path("path").asText());
    }

    @Test
    void fingerprintEhEstavelEntreDuasExecucoesEIndependenteDaOrdem() throws Exception {
        JsonNode a = report(FINDINGS);
        JsonNode b = report(FINDINGS);
        assertEquals(a, b);

        // mesma coleção em outra ordem: os mesmos fingerprints, cada um no mesmo achado
        JsonNode in = M.readTree(FINDINGS);
        com.fasterxml.jackson.databind.node.ArrayNode invertida = M.createArrayNode();
        for (int i = in.size() - 1; i >= 0; i--) {
            invertida.add(in.get(i));
        }
        assertEquals(fingerprints(a), fingerprints(M.readTree(CodeQualityWriter.write(invertida))));
    }

    @Test
    void fingerprintDiferenteParaAchadosDiferentes() throws Exception {
        assertEquals(3, fingerprints(report(FINDINGS)).size());

        String base = "{\"ruleId\":\"r\",\"severity\":\"HIGH\",\"title\":\"t\",\"filePath\":\"A.java\",\"lineNumber\":5%s}";
        String ref = fingerprints(report("[" + String.format(base, "") + "]")).iterator().next();
        for (String variante : new String[]{
                String.format(base, "").replace("\"r\"", "\"outra\""),
                String.format(base, "").replace("A.java", "B.java"),
                String.format(base, "").replace("\"t\"", "\"outro\""),
                String.format(base, "").replace(":5", ":6")}) {
            assertNotEquals(ref, fingerprints(report("[" + variante + "]")).iterator().next(), variante);
        }
    }

    @Test
    void comFingerprintDoServidorALinhaNaoMudaAIdentidade() throws Exception {
        String a = "[{\"ruleId\":\"r\",\"severity\":\"HIGH\",\"title\":\"t\",\"filePath\":\"A.java\",\"lineNumber\":5,\"fingerprint\":\"x\"}]";
        String b = a.replace(":5,", ":9,");
        assertEquals(fingerprints(report(a)), fingerprints(report(b)));
        assertNotEquals(fingerprints(report(a)), fingerprints(report(a.replace("\"x\"", "\"y\""))));
    }

    @Test
    void achadosIdenticosNaoColidemEShadowESuprimidosFicamDeFora() throws Exception {
        String igual = "{\"ruleId\":\"r\",\"severity\":\"HIGH\",\"title\":\"t\",\"filePath\":\"A.java\",\"lineNumber\":5}";
        String json = "[" + igual + "," + igual + ","
                + igual.replace("}", ",\"shadow\":true}") + ","
                + igual.replace("}", ",\"status\":\"SUPPRESSED\"}") + "]";
        JsonNode r = report(json);

        assertEquals(2, r.size(), "sombra e suprimidos não entram");
        assertEquals(2, fingerprints(r).size(), "o GitLab descarta fingerprint repetido: precisa ser único");
    }

    @Test
    void flagGitlabCodequalityELidaNaLinhaDeComando() {
        AuditCli.CliArgs a = AuditCli.parse(new String[]{"--system-id", "1", "--gitlab-codequality", "gl-code-quality-report.json"});
        assertEquals("gl-code-quality-report.json", a.gitlabCodeQualityFile);
        assertNull(AuditCli.parse(new String[]{"--system-id", "1"}).gitlabCodeQualityFile);
        assertTrue(CliParser.USAGE.contains("--gitlab-codequality"));
    }
}
