package com.sentinel.audit.service;

import com.sentinel.audit.insights.AnalyzerRunInfo;
import com.sentinel.audit.insights.AuditCompleteness;
import com.sentinel.audit.model.SourceType;
import com.sentinel.audit.model.Stack;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * SBOM e mapa do projeto são extras: nenhuma falha ao gravá-los derruba a auditoria, e a completude é gravada
 * antes e independentemente do mapa (uma auditoria incompleta não pode passar por completa).
 */
class AuditExtrasTest {

    @TempDir
    Path projectPath;

    /** Store que registra o que foi gravado e pode lançar exceção em cada gravação. */
    private static final class FakeStore extends AuditRunStore {
        boolean failSbom;
        boolean failCompleteness;
        boolean failContext;
        final List<String> sboms = new ArrayList<>();
        final List<AuditCompleteness.Result> completeness = new ArrayList<>();
        final List<String> contexts = new ArrayList<>();
        int contextAttempts;

        @Override
        void storeSbom(Long auditRunId, String sbom) {
            if (failSbom) {
                throw new IllegalStateException("banco fora do ar (sbom)");
            }
            sboms.add(sbom);
        }

        @Override
        void storeCompleteness(Long auditRunId, AuditCompleteness.Result result) {
            if (failCompleteness) {
                throw new IllegalStateException("banco fora do ar (completude)");
            }
            completeness.add(result);
        }

        @Override
        void storeContext(Long auditRunId, String json) {
            contextAttempts++;
            if (failContext) {
                throw new IllegalStateException("banco fora do ar (mapa)");
            }
            contexts.add(json);
        }
    }

    private static AuditOrchestrationService.AuditContext context() {
        return new AuditOrchestrationService.AuditContext("https://github.com/org/repo.git", "main", Stack.JAVA,
                "sistema", null, null, null, null, null, null, SourceType.GIT_URL, null, null);
    }

    private static List<AnalyzerRunInfo> runsWithFailure() {
        return List.of(new AnalyzerRunInfo("Semgrep", "OK", 3, 10L, null),
                new AnalyzerRunInfo("Gitleaks", "FALHOU", 0, 5L, "exceção"));
    }

    @Test
    void sbomGravadoQuandoOStoreFunciona() {
        FakeStore store = new FakeStore();

        AuditExtras.saveSbom(store, 1L, context(), projectPath);

        assertEquals(1, store.sboms.size());
        assertNotNull(store.sboms.get(0));
    }

    @Test
    void falhaAoGravarOSbomNaoPropaga() {
        FakeStore store = new FakeStore();
        store.failSbom = true;

        assertDoesNotThrow(() -> AuditExtras.saveSbom(store, 1L, context(), projectPath));
        assertTrue(store.sboms.isEmpty());
    }

    @Test
    void falhaAoGerarOSbomNaoPropaga() {
        FakeStore store = new FakeStore();

        // Contexto nulo faz a geração lançar NullPointerException antes de chegar ao store.
        assertDoesNotThrow(() -> AuditExtras.saveSbom(store, 1L, null, projectPath));
        assertTrue(store.sboms.isEmpty());
    }

    @Test
    void falhaDoMapaNaoPropagaEACompletudeJaFoiGravada() {
        FakeStore store = new FakeStore();
        store.failContext = true;

        assertDoesNotThrow(() -> AuditExtras.saveContext(store, 1L, projectPath, runsWithFailure()));

        assertEquals(1, store.contextAttempts, "o mapa foi tentado");
        assertTrue(store.contexts.isEmpty());
        assertEquals(1, store.completeness.size(), "a completude é gravada mesmo com o mapa falhando");
        AuditCompleteness.Result result = store.completeness.get(0);
        assertTrue(result.incomplete(), "um analisador que falhou deixa a auditoria incompleta");
        assertEquals(List.of("Gitleaks: falhou"), result.reasons());
    }

    @Test
    void falhaDaCompletudeNaoPropagaENaoImpedeOMapa() {
        FakeStore store = new FakeStore();
        store.failCompleteness = true;

        assertDoesNotThrow(() -> AuditExtras.saveContext(store, 1L, projectPath, runsWithFailure()));

        assertTrue(store.completeness.isEmpty());
        assertEquals(1, store.contexts.size(), "o mapa é gravado mesmo se a completude falhar");
        assertTrue(store.contexts.get(0).contains("Gitleaks"));
    }

    @Test
    void tudoFalhandoAindaNaoPropaga() {
        FakeStore store = new FakeStore();
        store.failSbom = true;
        store.failCompleteness = true;
        store.failContext = true;

        assertDoesNotThrow(() -> AuditExtras.saveSbom(store, 1L, context(), projectPath));
        assertDoesNotThrow(() -> AuditExtras.saveContext(store, 1L, projectPath, runsWithFailure()));
    }

    @Test
    void semFalhaGravaCompletudeEMapa() {
        FakeStore store = new FakeStore();

        AuditExtras.saveContext(store, 1L, projectPath, List.of(new AnalyzerRunInfo("Semgrep", "OK", 0, 1L, null)));

        assertEquals(1, store.completeness.size());
        assertFalse(store.completeness.get(0).incomplete());
        assertEquals(1, store.contexts.size());
    }
}
