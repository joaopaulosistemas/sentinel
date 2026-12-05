package com.sentinel.audit.pack;

import com.sentinel.audit.model.Finding;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.*;

/**
 * O catálogo de remediação é global: a chave mais longa contida no id do achado vence e, em chave repetida, vence o
 * pacote carregado por último. Estes testes garantem que nenhum pacote embutido repete chave de outro e que todo achado
 * que um pacote de arquitetura pode gerar recebe a orientação do próprio pacote, mesmo com todos os pacotes carregados.
 */
class ArchitectureRemediationKeysTest {

    private static List<RulePack> builtin() {
        PackLoader.Discovery d = PackLoader.discover(TestPacks.builtinRoot());
        assertEquals(Map.of(), d.rejected(), "pacotes embutidos rejeitados");
        assertFalse(d.packs().isEmpty(), "nenhum pacote embutido em " + TestPacks.builtinRoot().toAbsolutePath());
        return d.packs();
    }

    private static boolean isArchitecturePack(RulePack p) {
        return p.id().startsWith("arq-") || p.id().equals("core-architecture");
    }

    /**
     * Ids que a política do pacote pode gerar, no formato dos analisadores: camadas em ArchitecturePolicyAnalyzer,
     * convenções em ArchConventions, módulos em ModuleChecks, arquivos obrigatórios em ArchRequiredFiles e bibliotecas
     * em ComponentPolicyChecks.
     */
    static List<String> ruleIdsOf(ArchitecturePolicy pol) {
        Set<String> ids = new LinkedHashSet<>();
        pol.forbid().forEach(r -> ids.add("sentinel-arch-layer-" + r.from() + "-" + r.to()));
        pol.conventions().forEach(c -> ids.add("sentinel-arch-conv-" + c.id()));
        for (ArchitecturePolicy.ModuleRule m : pol.modules()) {
            if (!m.publicApi().isEmpty()) {
                ids.add("sentinel-arch-module-internal-" + m.id());
            }
            if (m.noCross()) {
                ids.add("sentinel-arch-module-cross-" + m.id());
            }
            if (m.noCycles()) {
                ids.add("sentinel-arch-module-cycle-" + m.id());
            }
        }
        if (!pol.requiredFiles().isEmpty()) {
            ids.add("sentinel-arch-required-file");
        }
        ArchitecturePolicy.Components c = pol.components();
        if (!c.forbidden().isEmpty()) {
            ids.add("sentinel-comp-forbidden");
        }
        if (!c.minVersion().isEmpty()) {
            ids.add("sentinel-comp-min-version");
        }
        if (!c.required().isEmpty()) {
            ids.add("sentinel-comp-required");
        }
        if (!c.approvedOnly().isEmpty()) {
            ids.add("sentinel-comp-not-approved");
        }
        return List.copyOf(ids);
    }

    /** A regra do catálogo aplicada só às entradas do pacote: a chave mais longa contida no id. */
    private static RemediationEntry bestOwn(RulePack p, String ruleId) {
        RemediationEntry best = null;
        for (RemediationEntry e : p.remediation()) {
            if (ruleId.contains(e.key()) && (best == null || e.key().length() > best.key().length())) {
                best = e;
            }
        }
        return best;
    }

    private static Finding finding(String ruleId) {
        Finding f = new Finding();
        f.setRuleId(ruleId);
        return f;
    }

    @Test
    void nenhumaChaveDeRemediacaoSeRepeteEntrePacotes() {
        Map<String, List<String>> donos = new TreeMap<>();
        for (RulePack p : builtin()) {
            for (String key : new LinkedHashSet<>(p.remediation().stream().map(RemediationEntry::key).toList())) {
                donos.computeIfAbsent(key, k -> new ArrayList<>()).add(p.id());
            }
        }
        Map<String, List<String>> repetidas = new LinkedHashMap<>();
        donos.forEach((k, v) -> {
            if (v.size() > 1) {
                repetidas.put(k, v);
            }
        });
        assertEquals(Map.of(), repetidas, "chave de remediação repetida entre pacotes (um sobrescreve o outro)");
    }

    @Test
    void todoAchadoDePacoteDeArquiteturaRecebeAOrientacaoDoProprioPacote() {
        List<RulePack> packs = builtin();
        RemediationCatalog.install(packs.stream().flatMap(p -> p.remediation().stream()).toList());
        try {
            List<String> problemas = new ArrayList<>();
            int conferidos = 0;
            for (RulePack p : packs) {
                if (!isArchitecturePack(p)) {
                    continue;
                }
                for (String id : ruleIdsOf(p.architecture())) {
                    conferidos++;
                    RemediationEntry own = bestOwn(p, id);
                    RemediationDto global = RemediationCatalog.forFinding(finding(id));
                    if (own == null) {
                        if (p.id().startsWith("arq-")) {
                            problemas.add(p.id() + ": " + id + " sem orientação no próprio pacote");
                        } else if (global != null) {
                            problemas.add(p.id() + ": " + id + " recebe orientação de outro pacote");
                        }
                    } else if (global == null || !own.summary().equals(global.summary())) {
                        problemas.add(p.id() + ": " + id + " recebe a orientação de outro pacote em vez de '" + own.key() + "'");
                    }
                }
            }
            assertTrue(conferidos >= 40, "esperava conferir os achados dos pacotes de arquitetura, conferiu " + conferidos);
            assertEquals(List.of(), problemas);
        } finally {
            TestPacks.registry();               // devolve o catálogo global como os outros testes esperam
        }
    }

    @Test
    void idsDeModuloLevamOIdDaRegraDoPacote() {
        Map<String, RulePack> byId = new LinkedHashMap<>();
        builtin().forEach(p -> byId.put(p.id(), p));
        assertEquals(List.of("sentinel-arch-module-internal-modulos", "sentinel-arch-module-cycle-modulos"),
                ruleIdsOf(byId.get("arq-monolito-modular").architecture()));
        assertTrue(ruleIdsOf(byId.get("arq-angular-nx").architecture()).contains("sentinel-arch-module-cycle-escopos"));
        assertTrue(ruleIdsOf(byId.get("arq-frontend-fsd").architecture()).containsAll(List.of(
                "sentinel-arch-module-internal-fatias-features", "sentinel-arch-module-cross-fatias-features")));
    }
}
