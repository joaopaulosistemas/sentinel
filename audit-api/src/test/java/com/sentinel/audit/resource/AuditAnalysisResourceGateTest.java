package com.sentinel.audit.resource;

import com.sentinel.audit.model.Category;
import com.sentinel.audit.model.Finding;
import com.sentinel.audit.model.FindingStatus;
import com.sentinel.audit.model.Severity;
import com.sentinel.audit.service.FindingLifecycleService;
import com.sentinel.audit.service.InvalidInputException;
import com.sentinel.audit.service.NewCodeGate;
import com.sentinel.audit.service.ResourceNotFoundException;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A rota do quality gate de código novo: repassa o limite ao serviço e devolve o veredito sem recalcular nada. */
class AuditAnalysisResourceGateTest {

    /** Serviço que devolve um veredito fixo e registra o que recebeu. */
    static class Fake extends FindingLifecycleService {
        final List<Object[]> calls = new ArrayList<>();
        NewCodeGate.Verdict verdict;

        @Override
        public NewCodeGate.Verdict newCodeGate(Long auditId, Severity threshold) {
            calls.add(new Object[] {auditId, threshold});
            if (auditId == 404L) {
                throw new ResourceNotFoundException("Auditoria não encontrada: 404");
            }
            return verdict;
        }
    }

    private static Finding finding(String rule, Severity severity) {
        Finding f = new Finding();
        f.setId(7L);
        f.setRuleId(rule);
        f.setFilePath("src/A.java");
        f.setCategory(Category.SECURITY);
        f.setSeverity(severity);
        f.setTitle(rule);
        f.setCodeSnippet("x()");
        f.setLineNumber(3);
        f.setStatus(FindingStatus.OPEN);
        return f;
    }

    private static AuditAnalysisResource resource(Fake fake) {
        AuditAnalysisResource r = new AuditAnalysisResource();
        r.lifecycle = fake;
        return r;
    }

    @Test
    void reprovadoTrazOsAchadosQueBarramEAsContagens() {
        Fake fake = new Fake();
        fake.verdict = new NewCodeGate.Verdict(NewCodeGate.Result.REPROVADO, Severity.HIGH,
                List.of(finding("sqli", Severity.CRITICAL)), 3, 5);

        AuditAnalysisResource.NewCodeGateResponse r = resource(fake).getNewCodeGate(9L, null);

        assertEquals(Long.valueOf(9L), r.auditId());
        assertEquals(NewCodeGate.Result.REPROVADO, r.result());
        assertFalse(r.passed());
        assertTrue(r.hasBaseline());
        assertEquals(Severity.HIGH, r.threshold());
        assertEquals(3, r.newCount());
        assertEquals(5, r.legacyCount());
        assertEquals(1, r.blocking().size());
        assertEquals("sqli", r.blocking().get(0).ruleId());
        assertEquals(Severity.CRITICAL, r.blocking().get(0).severity());
        assertNull(fake.calls.get(0)[1], "sem limite, o serviço decide (HIGH)");
    }

    @Test
    void limiteEhRepassadoSemDiferenciarMaiusculas() {
        Fake fake = new Fake();
        fake.verdict = new NewCodeGate.Verdict(NewCodeGate.Result.APROVADO, Severity.MEDIUM, List.of(), 2, 0);

        AuditAnalysisResource.NewCodeGateResponse r = resource(fake).getNewCodeGate(9L, " medium ");

        assertEquals(Severity.MEDIUM, fake.calls.get(0)[1]);
        assertTrue(r.passed());
        assertEquals(NewCodeGate.Result.APROVADO, r.result());
        assertTrue(r.blocking().isEmpty());

        resource(fake).getNewCodeGate(9L, "  ");
        assertNull(fake.calls.get(1)[1], "limite em branco vale como ausente");
    }

    @Test
    void semBaseNaoReprovaEAvisaQueNaoHaComparacao() {
        Fake fake = new Fake();
        fake.verdict = new NewCodeGate.Verdict(NewCodeGate.Result.SEM_BASE, Severity.HIGH, List.of(), 0, 0);

        AuditAnalysisResource.NewCodeGateResponse r = resource(fake).getNewCodeGate(1L, "HIGH");

        assertTrue(r.passed());
        assertFalse(r.hasBaseline());
        assertEquals(NewCodeGate.Result.SEM_BASE, r.result());
    }

    @Test
    void limiteInvalidoVira400SemConsultarOServico() {
        Fake fake = new Fake();
        InvalidInputException e = assertThrows(InvalidInputException.class,
                () -> resource(fake).getNewCodeGate(9L, "ALTO"));
        assertTrue(e.getMessage().contains("CRITICAL, HIGH, MEDIUM, LOW, INFO"), e.getMessage());
        assertTrue(fake.calls.isEmpty());
    }

    @Test
    void auditoriaInexistenteContinuaSendo404() {
        Fake fake = new Fake();
        assertThrows(ResourceNotFoundException.class, () -> resource(fake).getNewCodeGate(404L, null));
    }
}
