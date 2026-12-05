package com.sentinel.audit.review;

import com.sentinel.audit.pack.AuditPolicy;
import com.sentinel.audit.pack.RuleOverride;
import jakarta.enterprise.inject.Vetoed;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Regras locais em disco para o Semgrep: em observação ficam fora da nota; qualquer falha deixa a auditoria seguir. */
class LocalRuleMaterializerTest {

    /** Regras que rodam no sistema, sem banco. */
    @Vetoed // fora do CDI: herda de um bean e, sem isto, o Quarkus acusa dependência ambígua
    static final class FakeReview extends ReviewService {
        List<RuleProposal> running = new ArrayList<>();
        RuntimeException error;

        @Override
        public List<RuleProposal> runningRules(Long systemId) {
            if (error != null) {
                throw error;
            }
            return running;
        }
    }

    private static String yaml(String slug) {
        return """
                rules:
                  - id: local-%s
                    languages: [java]
                    message: Use o logger
                    severity: WARNING
                    pattern: System.out.println(...)
                """.formatted(slug);
    }

    private static RuleProposal rule(String slug, RuleStage stage, String yaml) {
        RuleProposal r = new RuleProposal();
        r.setSystemId(1L);
        r.setSlug(slug);
        r.setStage(stage);
        r.setSemgrepYaml(yaml);
        return r;
    }

    private LocalRuleMaterializer materializer;
    private FakeReview review;
    private AuditPolicy base;
    private final List<AuditPolicy> created = new ArrayList<>();

    @BeforeEach
    void setUp() {
        review = new FakeReview();
        materializer = new LocalRuleMaterializer();
        materializer.review = review;
        base = new AuditPolicy("default", List.of(), Map.of(), Map.of());
    }

    @AfterEach
    void tearDown() {
        created.forEach(materializer::cleanup);
    }

    private AuditPolicy apply() {
        AuditPolicy out = materializer.apply(base, 1L);
        created.add(out);
        return out;
    }

    @Test
    void semRegrasLocaisAPoliticaNaoMuda() {
        assertSame(base, apply());
        assertNull(base.localRulesDir());
    }

    @Test
    void semPoliticaSistemaOuServicoNaoFazNada() {
        assertNull(materializer.apply(null, 1L));
        assertSame(base, materializer.apply(base, null));

        LocalRuleMaterializer bare = new LocalRuleMaterializer();
        assertSame(base, bare.apply(base, 1L));
    }

    @Test
    void escreveCadaRegraNumArquivoComOIdDela() throws IOException {
        review.running = List.of(rule("sem-print", RuleStage.PROMOTED, yaml("sem-print")),
                rule("sem-trace", RuleStage.OBSERVING, yaml("sem-trace")));

        AuditPolicy out = apply();

        Path dir = out.localRulesDir();
        assertNotNull(dir);
        assertEquals(yaml("sem-print"), Files.readString(dir.resolve("sem-print.yml"), StandardCharsets.UTF_8));
        assertEquals(yaml("sem-trace"), Files.readString(dir.resolve("sem-trace.yml"), StandardCharsets.UTF_8));
        assertEquals("default", out.profileId());
    }

    @Test
    void regraEmObservacaoEntraEmModoSombraEPromovidaPesaNaNota() {
        review.running = List.of(rule("sem-print", RuleStage.PROMOTED, yaml("sem-print")),
                rule("sem-trace", RuleStage.OBSERVING, yaml("sem-trace")));

        AuditPolicy out = apply();

        RuleOverride observing = out.overrideFor("local-sem-trace");
        assertNotNull(observing);
        assertEquals(Boolean.TRUE, observing.shadow(), "em observação não pesa na nota");
        assertFalse(observing.disabled());
        assertNull(out.overrideFor("local-sem-print"), "promovida roda como qualquer regra");
        assertNotNull(out.overrideFor("audit-rules.local.local-sem-trace"), "o id do Semgrep vem com o caminho na frente");
    }

    @Test
    void regraQueNaoPassaNaValidacaoFicaDeFora() throws IOException {
        review.running = List.of(rule("sem-print", RuleStage.PROMOTED, yaml("sem-print")),
                rule("quebrada", RuleStage.OBSERVING, "rules: [ nao fecha"),
                rule("perigosa", RuleStage.PROMOTED, yaml("perigosa") + "    fix: rm -rf /\n"));

        AuditPolicy out = apply();

        try (var files = Files.list(out.localRulesDir())) {
            assertEquals(List.of("sem-print.yml"), files.map(p -> p.getFileName().toString()).toList());
        }
        assertNull(out.overrideFor("local-quebrada"));
    }

    @Test
    void todasInvalidasNaoCriaPasta() {
        review.running = List.of(rule("quebrada", RuleStage.OBSERVING, "rules: [ nao fecha"));

        assertSame(base, apply());
    }

    @Test
    void falhaAoLerAsRegrasDeixaAAuditoriaSeguir() {
        review.error = new IllegalStateException("banco fora do ar");

        assertSame(base, apply());
    }

    @Test
    void limpezaApagaAPastaCriada() {
        review.running = List.of(rule("sem-print", RuleStage.PROMOTED, yaml("sem-print")));
        AuditPolicy out = materializer.apply(base, 1L);
        Path dir = out.localRulesDir();
        assertTrue(Files.isDirectory(dir));

        materializer.cleanup(out);

        assertFalse(Files.exists(dir));
    }

    @Test
    void limpezaSemPastaOuSemPoliticaNaoFazNada() {
        materializer.cleanup(null);
        materializer.cleanup(base);
        materializer.cleanup(base.withLocalRules(Path.of("/nao/existe/sentinel-teste"), java.util.Set.of()));
    }
}
