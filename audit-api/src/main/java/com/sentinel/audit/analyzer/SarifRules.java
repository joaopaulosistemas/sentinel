package com.sentinel.audit.analyzer;

import tools.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.List;

/**
 * Regras ({@code reportingDescriptor}) de uma execução SARIF e a busca da regra de cada resultado (SARIF 2.1.0,
 * seções 3.27.5 a 3.27.7 e 3.52). A regra pode estar no {@code tool.driver} ou numa extensão ({@code tool.extensions[]},
 * como os pacotes de consultas do CodeQL); o resultado a aponta por {@code ruleIndex}/{@code rule.index}, por
 * {@code ruleId}/{@code rule.id} e, se vier de extensão, por {@code rule.toolComponent.index}.
 */
final class SarifRules {

    /** Índice ausente ({@code -1} é o padrão da spec para "não informado"). */
    private static final int SEM_INDICE = -1;

    private final List<JsonNode> driver;
    private final List<List<JsonNode>> extensions;

    private SarifRules(List<JsonNode> driver, List<List<JsonNode>> extensions) {
        this.driver = List.copyOf(driver);
        this.extensions = List.copyOf(extensions);
    }

    /** Lê as regras do {@code tool} de uma execução ({@code runs[n]}). */
    static SarifRules of(JsonNode run) {
        JsonNode tool = run.path("tool");
        List<List<JsonNode>> exts = new ArrayList<>();
        for (JsonNode ext : tool.path("extensions")) {
            exts.add(rulesOf(ext));
        }
        return new SarifRules(rulesOf(tool.path("driver")), exts);
    }

    private static List<JsonNode> rulesOf(JsonNode component) {
        List<JsonNode> out = new ArrayList<>();
        for (JsonNode rule : component.path("rules")) {
            out.add(rule);
        }
        return out;
    }

    /** Id da regra do resultado: {@code ruleId}, {@code rule.id} ou o id da regra achada pelo índice; vazio se nenhum. */
    String ruleId(JsonNode result, JsonNode rule) {
        String id = result.path("ruleId").asString(result.path("rule").path("id").asString(""));
        if (id.isBlank() && rule != null) {
            id = rule.path("id").asString("");
        }
        return id;
    }

    /**
     * Regra do resultado, ou {@code null}. O índice vale primeiro (é o que a spec manda seguir quando os dois vêm);
     * sem índice útil, procura pelo id no componente apontado e, se não houver componente, no driver e nas extensões.
     */
    JsonNode find(JsonNode result) {
        JsonNode ref = result.path("rule");
        int componentIndex = ref.path("toolComponent").path("index").asInt(SEM_INDICE);
        List<JsonNode> component = component(componentIndex);
        int index = result.path("ruleIndex").asInt(ref.path("index").asInt(SEM_INDICE));
        if (component != null && index >= 0 && index < component.size()) {
            return component.get(index);
        }
        String id = result.path("ruleId").asString(ref.path("id").asString(""));
        if (id.isBlank()) {
            return null;
        }
        if (componentIndex != SEM_INDICE) {
            return component == null ? null : byId(component, id);
        }
        JsonNode rule = byId(driver, id);
        for (int i = 0; rule == null && i < extensions.size(); i++) {
            rule = byId(extensions.get(i), id);     // id sem toolComponent: ferramentas que não indicam a extensão
        }
        return rule;
    }

    /** Componente da referência: o driver quando não há {@code toolComponent}, a extensão do índice, ou nulo se inválido. */
    private List<JsonNode> component(int toolComponentIndex) {
        if (toolComponentIndex == SEM_INDICE) {
            return driver;
        }
        return toolComponentIndex >= 0 && toolComponentIndex < extensions.size() ? extensions.get(toolComponentIndex) : null;
    }

    private static JsonNode byId(List<JsonNode> rules, String id) {
        for (JsonNode rule : rules) {
            if (id.equals(rule.path("id").asString(""))) {
                return rule;
            }
        }
        return null;
    }
}
