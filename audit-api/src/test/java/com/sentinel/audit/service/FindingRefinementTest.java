package com.sentinel.audit.service;

import com.sentinel.audit.model.Category;
import com.sentinel.audit.model.Finding;
import com.sentinel.audit.model.LocalSnapshot;
import com.sentinel.audit.model.Severity;
import com.sentinel.audit.model.SourceType;
import com.sentinel.audit.model.Stack;
import com.sentinel.audit.pack.AuditPolicy;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Regra de segurança da auditoria de PR ({@code onlyChangedFiles}): sem branch base, ou sem saber o que mudou,
 * nenhum achado é escondido; com a lista de alterados, só os achados desses arquivos ficam.
 */
class FindingRefinementTest {

    @TempDir
    Path clonedPath;

    /** Banco fora do caminho: sem base de comparação e sem qualidade de regras. */
    private final AuditRunStore store = new AuditRunStore() {
        @Override
        FindingLifecycleService.Baseline loadBaselineSafely(Long auditRunId) {
            return FindingLifecycleService.Baseline.empty();
        }

        @Override
        Map<String, RuleQualityService.RuleQuality> loadRuleQualitySafely() {
            return Map.of();
        }
    };

    /** Ingestão que devolve um resultado fixo e conta quantas vezes o git foi consultado. */
    private static final class FakeIngestion extends IngestionService {
        private final ChangedFiles.Result result;
        int calls;

        FakeIngestion(ChangedFiles.Result result) {
            this.result = result;
        }

        @Override
        public ChangedFiles.Result changedFiles(String repoUrl, Path clonedPath, String baseRef, String token, String hosts) {
            calls++;
            return result;
        }

        @Override
        public ChangedFiles.Result changedFilesLocal(String relative, Path clonedPath, String baseRef) {
            calls++;
            return result;
        }
    }

    private static Finding finding(String file, int line) {
        Finding f = new Finding();
        f.setCategory(Category.SECURITY);
        f.setSeverity(Severity.HIGH);
        f.setTitle("achado em " + file);
        f.setDescription("d");
        f.setRuleId("regra-" + file);
        f.setFilePath(file);
        f.setLineNumber(line);
        return f;
    }

    private static List<Finding> findings() {
        return new ArrayList<>(List.of(finding("src/A.java", 1), finding("src/B.java", 2), finding("src/C.java", 3)));
    }

    private static AuditOrchestrationService.AuditContext remote(String baseRef) {
        return new AuditOrchestrationService.AuditContext("https://github.com/org/repo.git", "feature", Stack.JAVA,
                "sistema", null, baseRef, null, null, null, null, SourceType.GIT_URL, null, null);
    }

    private static AuditOrchestrationService.AuditContext local(String baseRef, LocalSnapshot snapshot) {
        return new AuditOrchestrationService.AuditContext(null, "feature", Stack.JAVA, "sistema", null, baseRef,
                null, null, null, null, SourceType.LOCAL_PATH, "projeto", snapshot);
    }

    private List<String> refine(FakeIngestion ingestion, AuditOrchestrationService.AuditContext context) {
        FindingRefinement refinement = new FindingRefinement(store, new AuditProgressTracker(), ingestion);
        List<Finding> out = refinement.refine(1L, context, clonedPath,
                new AnalyzerRunner.Analysis(findings(), List.of()), AuditPolicy.defaults(List.of()));
        return out.stream().map(Finding::getFilePath).sorted().toList();
    }

    @Test
    void semBranchBaseDevolveTodosOsAchadosSemConsultarOGit() {
        for (String baseRef : new String[] {null, "", "   "}) {
            FakeIngestion ingestion = new FakeIngestion(new ChangedFiles.Result(Set.of("src/A.java"), false, null));

            assertEquals(List.of("src/A.java", "src/B.java", "src/C.java"), refine(ingestion, remote(baseRef)),
                    "baseRef '" + baseRef + "' não é auditoria de PR: nada pode sumir");
            assertEquals(0, ingestion.calls, "sem branch base o git não é consultado");
        }
    }

    @Test
    void semSaberOQueMudouMantemTodosOsAchados() {
        FakeIngestion ingestion = new FakeIngestion(new ChangedFiles.Result(null, false, "branch base não encontrado"));

        assertEquals(List.of("src/A.java", "src/B.java", "src/C.java"), refine(ingestion, remote("main")));
        assertEquals(1, ingestion.calls);
    }

    @Test
    void comAListaDeAlteradosFicamSoOsAchadosDessesArquivos() {
        FakeIngestion ingestion = new FakeIngestion(
                new ChangedFiles.Result(Set.of("src/A.java", "src/C.java", "docs/README.md"), false, null));

        assertEquals(List.of("src/A.java", "src/C.java"), refine(ingestion, remote("main")));
        assertEquals(1, ingestion.calls);
    }

    @Test
    void comparacaoAproximadaTambemFiltra() {
        FakeIngestion ingestion = new FakeIngestion(new ChangedFiles.Result(Set.of("src/B.java"), true, null));

        assertEquals(List.of("src/B.java"), refine(ingestion, remote("main")));
    }

    @Test
    void pastaLocalComHistoricoUsaODiffLocal() {
        FakeIngestion ingestion = new FakeIngestion(new ChangedFiles.Result(Set.of("src/B.java"), false, null));

        assertEquals(List.of("src/B.java"), refine(ingestion, local("main", LocalSnapshot.COMMIT)));
        assertEquals(1, ingestion.calls);
    }

    @Test
    void pastaLocalComoEstaNaoTemHistoricoEMantemTodos() {
        FakeIngestion ingestion = new FakeIngestion(new ChangedFiles.Result(Set.of("src/B.java"), false, null));

        assertEquals(List.of("src/A.java", "src/B.java", "src/C.java"), refine(ingestion, local("main", LocalSnapshot.TREE)));
        assertEquals(0, ingestion.calls, "sem histórico não há o que comparar");
    }
}
