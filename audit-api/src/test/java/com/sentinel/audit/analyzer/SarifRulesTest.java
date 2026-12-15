package com.sentinel.audit.analyzer;

import com.sentinel.audit.config.JsonMappers;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** A busca da regra de um resultado SARIF no driver e nas extensões (SARIF 2.1.0, seção 3.52). */
class SarifRulesTest {

    private static final ObjectMapper JSON = JsonMappers.padrao();

    private static JsonNode json(String text) {
        return JSON.readTree(text);
    }

    @Test
    void semToolComponenteProcuraNoDriverPeloId() {
        SarifRules rules = SarifRules.of(json("{\"tool\":{\"driver\":{\"rules\":[{\"id\":\"a\"},{\"id\":\"b\"}]}}}"));

        JsonNode achada = rules.find(json("{\"ruleId\":\"b\"}"));

        assertEquals("b", achada.path("id").asString(""));
    }

    @Test
    void semToolComponenteTambemProcuraNasExtensoes() {
        SarifRules rules = SarifRules.of(json(
                "{\"tool\":{\"driver\":{\"rules\":[]},\"extensions\":[{\"rules\":[{\"id\":\"ext\"}]}]}}"));

        JsonNode achada = rules.find(json("{\"ruleId\":\"ext\"}"));

        assertEquals("ext", achada.path("id").asString(""));
    }

    @Test
    void comToolComponenteSoProcuraNaquelaExtensao() {
        SarifRules rules = SarifRules.of(json(
                "{\"tool\":{\"driver\":{\"rules\":[{\"id\":\"x\"}]},\"extensions\":[{\"rules\":[]},{\"rules\":[{\"id\":\"x\"}]}]}}"));

        JsonNode naPrimeira = rules.find(json("{\"rule\":{\"id\":\"x\",\"toolComponent\":{\"index\":0}}}"));
        JsonNode naSegunda = rules.find(json("{\"rule\":{\"id\":\"x\",\"toolComponent\":{\"index\":1}}}"));

        assertNull(naPrimeira);
        assertEquals("x", naSegunda.path("id").asString(""));
    }

    @Test
    void driverEExtensaoVaziosNaoSeConfundem() {
        // List.copyOf devolve a mesma lista vazia para os dois: comparar referências trataria a extensão como o driver
        SarifRules rules = SarifRules.of(json(
                "{\"tool\":{\"driver\":{\"rules\":[]},\"extensions\":[{\"rules\":[]}]}}"));

        JsonNode achada = rules.find(json("{\"rule\":{\"id\":\"y\",\"toolComponent\":{\"index\":0}}}"));

        assertNull(achada);
    }

    @Test
    void toolComponenteForaDoIntervaloNaoAchaRegra() {
        SarifRules rules = SarifRules.of(json("{\"tool\":{\"driver\":{\"rules\":[{\"id\":\"z\"}]}}}"));

        assertNull(rules.find(json("{\"rule\":{\"id\":\"z\",\"toolComponent\":{\"index\":5}}}")));
    }
}
