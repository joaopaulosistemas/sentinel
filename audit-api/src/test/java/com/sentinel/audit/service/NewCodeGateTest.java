package com.sentinel.audit.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sentinel.audit.model.Category;
import com.sentinel.audit.model.Finding;
import com.sentinel.audit.model.FindingStatus;
import com.sentinel.audit.model.Severity;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Gate por código novo: separa novos de legados entre duas execuções e reprova só pelos novos. */
class NewCodeGateTest {

    private static Finding code(String rule, String file, String snippet, Severity severity, int line) {
        Finding f = new Finding();
        f.setRuleId(rule);
        f.setFilePath(file);
        f.setCategory(Category.SECURITY);
        f.setSeverity(severity);
        f.setTitle(rule + " em " + file);
        f.setCodeSnippet(snippet);
        f.setLineNumber(line);
        f.setStatus(FindingStatus.OPEN);
        return f;
    }

    private static Finding dependency(String ids) {
        Finding f = new Finding();
        f.setRuleId("osv-g:lib");
        f.setFilePath("pom.xml");
        f.setCategory(Category.DEPENDENCY);
        f.setSeverity(Severity.HIGH);
        f.setTitle("Dependência vulnerável: g:lib");
        f.setCodeSnippet(ids);
        f.setStatus(FindingStatus.OPEN);
        return f;
    }

    /** Impressões digitais de uma execução anterior, calculadas como a auditoria calcula. */
    private static Set<String> baseOf(Finding... findings) {
        List<Finding> list = List.of(findings);
        FindingLifecycleService.apply(list, FindingLifecycleService.Baseline.empty());
        return NewCodeGate.fingerprints(list);
    }

    @Test
    void achadoQueJaExistiaNaBaseEhLegadoMesmoEmOutraLinha() {
        Set<String> base = baseOf(code("sql", "A.java", "q(\"x\" + id)", Severity.CRITICAL, 10));
        Finding moved = code("sql", "A.java", "  q(\"x\"   + id)", Severity.CRITICAL, 240);

        NewCodeGate.Separation s = NewCodeGate.separate(List.of(moved), base);

        assertTrue(s.newFindings().isEmpty());
        assertEquals(List.of(moved), s.legacyFindings());
    }

    @Test
    void legadoGraveNaoReprovaONovoReprova() {
        Set<String> base = baseOf(code("pwd", "C.java", "password = \"x\"", Severity.CRITICAL, 5));
        Finding legacy = code("pwd", "C.java", "password = \"x\"", Severity.CRITICAL, 5);
        Finding added = code("sql", "A.java", "q(\"x\" + id)", Severity.HIGH, 12);

        NewCodeGate.Verdict onlyLegacy = NewCodeGate.evaluate(List.of(legacy), base, Severity.HIGH);
        assertEquals(NewCodeGate.Result.APROVADO, onlyLegacy.result());
        assertTrue(onlyLegacy.passed());
        assertEquals(0, onlyLegacy.newCount());
        assertEquals(1, onlyLegacy.legacyCount());

        NewCodeGate.Verdict withNew = NewCodeGate.evaluate(List.of(legacy, added), base, Severity.HIGH);
        assertEquals(NewCodeGate.Result.REPROVADO, withNew.result());
        assertFalse(withNew.passed());
        assertEquals(List.of(added), withNew.blocking());
        assertEquals(1, withNew.newCount());
        assertEquals(1, withNew.legacyCount());
    }

    @Test
    void novoAbaixoDoLimiteNaoReprovaMasContaComoNovo() {
        Set<String> base = baseOf();
        Finding medium = code("xss", "B.java", "innerHTML = v", Severity.MEDIUM, 3);

        NewCodeGate.Verdict v = NewCodeGate.evaluate(List.of(medium), base, Severity.HIGH);

        assertEquals(NewCodeGate.Result.APROVADO, v.result());
        assertTrue(v.blocking().isEmpty());
        assertEquals(1, v.newCount());
        assertEquals(NewCodeGate.Result.REPROVADO, NewCodeGate.evaluate(List.of(medium), base, Severity.MEDIUM).result());
    }

    @Test
    void semLimiteUsaHigh() {
        Finding high = code("sql", "A.java", "q", Severity.HIGH, 1);
        Finding medium = code("xss", "B.java", "h", Severity.MEDIUM, 1);

        NewCodeGate.Verdict v = NewCodeGate.evaluate(List.of(high, medium), Set.of(), null);

        assertEquals(Severity.HIGH, v.threshold());
        assertEquals(List.of(high), v.blocking());
    }

    @Test
    void semExecucaoAnteriorNaoHaComoSepararEOGateNaoReprova() {
        Finding critical = code("pwd", "C.java", "password = \"x\"", Severity.CRITICAL, 5);

        NewCodeGate.Verdict v = NewCodeGate.evaluate(List.of(critical), null, Severity.LOW);

        assertEquals(NewCodeGate.Result.SEM_BASE, v.result());
        assertTrue(v.passed());
        assertTrue(v.blocking().isEmpty());
        assertEquals(0, v.newCount());
        assertEquals(0, v.legacyCount());
    }

    @Test
    void suprimidoESombraNaoEntramNoGate() {
        Finding suppressed = code("pwd", "C.java", "password = \"x\"", Severity.CRITICAL, 5);
        suppressed.setStatus(FindingStatus.SUPPRESSED);
        Finding shadow = code("rascunho", "D.java", "y", Severity.CRITICAL, 7);
        shadow.setShadow(true);

        NewCodeGate.Verdict v = NewCodeGate.evaluate(List.of(suppressed, shadow), Set.of(), Severity.LOW);

        assertEquals(NewCodeGate.Result.APROVADO, v.result());
        assertEquals(0, v.newCount());
        assertEquals(0, v.legacyCount());
    }

    @Test
    void dependenciaDaBaseNoFormatoAntigoEhLegado() {
        Set<String> base = Set.of(Fingerprints.legacyDependency(dependency("CVE-1")));
        Finding dep = dependency("CVE-1");

        NewCodeGate.Verdict v = NewCodeGate.evaluate(List.of(dep), base, Severity.HIGH);

        assertEquals(NewCodeGate.Result.APROVADO, v.result());
        assertEquals(1, v.legacyCount());
    }

    @Test
    void vulnerabilidadeNovaNaMesmaDependenciaEhNova() {
        Set<String> base = baseOf(dependency("CVE-1"));
        Finding dep = dependency("CVE-1, CVE-2");

        NewCodeGate.Verdict v = NewCodeGate.evaluate(List.of(dep), base, Severity.HIGH);

        assertEquals(NewCodeGate.Result.REPROVADO, v.result());
        assertEquals(List.of(dep), v.blocking());
    }

    @Test
    void segundaOcorrenciaIgualNoMesmoArquivoEhNova() {
        Set<String> base = baseOf(code("pwd", "C.java", "password = \"x\"", Severity.HIGH, 5));
        List<Finding> current = List.of(
                code("pwd", "C.java", "password = \"x\"", Severity.HIGH, 5),
                code("pwd", "C.java", "password = \"x\"", Severity.HIGH, 90));
        FindingLifecycleService.apply(current, FindingLifecycleService.Baseline.empty());

        NewCodeGate.Separation s = NewCodeGate.separate(current, base);

        assertEquals(List.of(current.get(0)), s.legacyFindings());
        assertEquals(List.of(current.get(1)), s.newFindings());
    }

    @Test
    void semFingerprintGravadoCalculaNaHora() {
        Set<String> base = Set.of(Fingerprints.compute(code("sql", "A.java", "q", Severity.HIGH, 1)));
        Finding semGravar = code("sql", "A.java", "q", Severity.HIGH, 40);

        assertEquals(List.of(semGravar), NewCodeGate.separate(List.of(semGravar), base).legacyFindings());
    }

    @Test
    void severidadeAusenteNaoReprova() {
        Finding semSeveridade = code("x", "A.java", "q", null, 1);

        NewCodeGate.Verdict v = NewCodeGate.evaluate(List.of(semSeveridade), Set.of(), Severity.LOW);

        assertEquals(NewCodeGate.Result.APROVADO, v.result());
        assertEquals(1, v.newCount());
    }
}
