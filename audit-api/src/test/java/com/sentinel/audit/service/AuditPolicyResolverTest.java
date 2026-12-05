package com.sentinel.audit.service;

import com.sentinel.audit.pack.AuditPolicy;
import com.sentinel.audit.pack.PackRegistry;
import com.sentinel.audit.pack.SystemTuning;
import com.sentinel.audit.review.LocalRuleMaterializer;
import com.sentinel.audit.tuning.SystemTuningService;
import jakarta.enterprise.inject.Vetoed;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Política da auditoria: perfil, ajustes do sistema e regras locais; ajuste ilegível nunca derruba a auditoria. */
class AuditPolicyResolverTest {

    /** Registro de pacotes sem disco: só os perfis "default" e "estrito" existem. */
    @Vetoed // fora do CDI: herda de um bean e, sem isto, o Quarkus acusa dependência ambígua
    static final class FakeRegistry extends PackRegistry {
        final List<String> asked = new ArrayList<>();

        @Override
        public AuditPolicy policyFor(String profileId) {
            asked.add(profileId);
            if (profileId == null || profileId.isBlank() || "default".equals(profileId)) {
                return new AuditPolicy("default", List.of(), Map.of(), Map.of());
            }
            if ("estrito".equals(profileId)) {
                return new AuditPolicy("estrito", List.of(), Map.of(), Map.of("max-critical", 0));
            }
            throw new IllegalArgumentException("Perfil inexistente: " + profileId);
        }

        @Override
        public Snapshot snapshot() {
            return new Snapshot(List.of(), Map.of(), Map.of(), List.of(), List.of(), Instant.EPOCH, Map.of());
        }
    }

    @Vetoed // fora do CDI: herda de um bean e, sem isto, o Quarkus acusa dependência ambígua
    static final class FakeTuning extends SystemTuningService {
        SystemTuning tuning = SystemTuning.EMPTY;
        RuntimeException error;
        final List<Long> asked = new ArrayList<>();

        @Override
        public SystemTuning load(Long systemId) {
            asked.add(systemId);
            if (error != null) {
                throw error;
            }
            return tuning;
        }
    }

    /** Regras locais sem disco: marca a política com uma pasta e registra o que foi liberado. */
    @Vetoed // fora do CDI: herda de um bean e, sem isto, o Quarkus acusa dependência ambígua
    static final class FakeLocalRules extends LocalRuleMaterializer {
        static final Path DIR = Path.of("/tmp/sentinel-local-rules-teste");
        final List<Long> applied = new ArrayList<>();
        final List<AuditPolicy> cleaned = new ArrayList<>();

        @Override
        public AuditPolicy apply(AuditPolicy policy, Long systemId) {
            applied.add(systemId);
            return policy.withLocalRules(DIR, Set.of("local-x"));
        }

        @Override
        public void cleanup(AuditPolicy policy) {
            cleaned.add(policy);
        }
    }

    private static final SystemTuning SEM_SEMGREP =
            new SystemTuning(Map.of(), Map.of(), Set.of(), Set.of(), Set.of("semgrep"));

    private AuditPolicyResolver resolver;
    private FakeRegistry registry;
    private FakeTuning tuning;
    private FakeLocalRules localRules;

    @BeforeEach
    void setUp() {
        registry = new FakeRegistry();
        tuning = new FakeTuning();
        localRules = new FakeLocalRules();
        resolver = new AuditPolicyResolver();
        resolver.packRegistry = registry;
        resolver.tuningService = tuning;
        resolver.localRules = localRules;
    }

    @Test
    void semAjustesAPoliticaEExatamenteADoPerfil() {
        AuditPolicy policy = resolver.resolve("estrito", SystemTuning.EMPTY);

        assertEquals("estrito", policy.profileId());
        assertEquals(0, policy.threshold("max-critical", 99));
        assertFalse(policy.analyzerDisabled("semgrep"));
    }

    @Test
    void ajustesDoSistemaVemPorCimaDoPerfil() {
        AuditPolicy policy = resolver.resolve("estrito", SEM_SEMGREP);

        assertEquals("estrito", policy.profileId());
        assertTrue(policy.analyzerDisabled("semgrep"));
        assertEquals(0, policy.threshold("max-critical", 99), "o limite do perfil continua");
    }

    @Test
    void perfilInexistenteCaiNoPadraoEmVezDeDerrubarAAuditoria() {
        AuditPolicy policy = resolver.resolve("sumiu", SEM_SEMGREP);

        assertEquals("default", policy.profileId());
        assertEquals(java.util.Arrays.asList("sumiu", null), registry.asked);
        assertTrue(policy.analyzerDisabled("semgrep"), "os ajustes do sistema valem também no perfil padrão");
    }

    @Test
    void auditoriaUsaOsAjustesDoSistemaEAsRegrasLocais() {
        tuning.tuning = SEM_SEMGREP;

        AuditPolicy policy = resolver.forAudit("estrito", 7L);

        assertEquals(List.of(7L), tuning.asked);
        assertEquals(List.of(7L), localRules.applied);
        assertTrue(policy.analyzerDisabled("semgrep"));
        assertEquals(FakeLocalRules.DIR, policy.localRulesDir());
    }

    @Test
    void ajusteIlegivelValeComoSemAjuste() {
        tuning.error = new IllegalStateException("conexão recusada");

        AuditPolicy policy = resolver.forAudit("estrito", 7L);

        assertEquals("estrito", policy.profileId());
        assertFalse(policy.analyzerDisabled("semgrep"));
        assertEquals(FakeLocalRules.DIR, policy.localRulesDir(), "as regras locais seguem valendo");
    }

    @Test
    void semSistemaNaoConsultaAjustes() {
        AuditPolicy policy = resolver.forAudit(null, null);

        assertTrue(tuning.asked.isEmpty());
        assertEquals("default", policy.profileId());
    }

    @Test
    void foraDoCdiFuncionaSemAjustesNemRegrasLocais() {
        AuditPolicyResolver bare = new AuditPolicyResolver();
        bare.packRegistry = registry;

        AuditPolicy policy = bare.forAudit("estrito", 7L);

        assertEquals("estrito", policy.profileId());
        assertNull(policy.localRulesDir());
        bare.cleanup(policy); // não lança
    }

    @Test
    void limpezaRepassaAPoliticaInclusiveNula() {
        AuditPolicy policy = resolver.forAudit("estrito", 7L);

        resolver.cleanup(policy);
        resolver.cleanup(null);

        assertEquals(2, localRules.cleaned.size());
        assertSame(policy, localRules.cleaned.get(0));
        assertNull(localRules.cleaned.get(1));
    }
}
