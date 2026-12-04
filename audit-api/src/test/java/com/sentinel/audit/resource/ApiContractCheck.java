package com.sentinel.audit.resource;

import tools.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * As regras do contrato OpenAPI, sobre o documento já em JSON: cada rota tem resumo, descrição, tag e resposta de sucesso
 * com tipo de mídia (e esquema quando é JSON); as rotas com parâmetro de caminho documentam o 404 e as com corpo o 400,
 * ambos num dos dois formatos de erro ({@code ApiError} ou {@code ApiKeyError}); o MCP pode responder só 405; todo parâmetro tem descrição; todo corpo JSON descreve cada propriedade e nenhum exemplo parece um segredo. Devolve uma linha por violação, no formato
 * {@code METODO /caminho: o que falta}, e a lista vazia quando o contrato está completo.
 */
public final class ApiContractCheck {

    private static final Set<String> VERBS = Set.of("get", "post", "put", "delete", "patch");
    private static final List<String> OUTSIDE_STANDARD_ERRORS = List.of("/api/v1/health", "/api/v1/webhooks/", "/mcp/");
    private static final String JSON = "application/json";
    private static final java.util.regex.Pattern SECRET_LOOKING =
            java.util.regex.Pattern.compile("ghp_|glpat-|\\bsk-|AKIA[0-9A-Z]{12}|\\b[0-9a-fA-F]{32,}\\b");

    private ApiContractCheck() {
    }

    /** "GET /api/v1/systems" -> a operação, em ordem estável. */
    public static Map<String, JsonNode> operations(JsonNode document) {
        Map<String, JsonNode> out = new TreeMap<>();
        Iterator<Map.Entry<String, JsonNode>> paths = document.path("paths").properties().iterator();
        while (paths.hasNext()) {
            Map.Entry<String, JsonNode> path = paths.next();
            Iterator<Map.Entry<String, JsonNode>> items = path.getValue().properties().iterator();
            while (items.hasNext()) {
                Map.Entry<String, JsonNode> item = items.next();
                if (VERBS.contains(item.getKey())) {
                    out.put(item.getKey().toUpperCase() + " " + path.getKey(), item.getValue());
                }
            }
        }
        return out;
    }

    public static List<String> violations(JsonNode document) {
        List<String> found = new ArrayList<>();
        Iterator<Map.Entry<String, JsonNode>> paths = document.path("paths").properties().iterator();
        while (paths.hasNext()) {
            Map.Entry<String, JsonNode> path = paths.next();
            String pathName = path.getKey();
            checkParameters("path " + pathName, path.getValue().path("parameters"), found);
            Iterator<Map.Entry<String, JsonNode>> items = path.getValue().properties().iterator();
            while (items.hasNext()) {
                Map.Entry<String, JsonNode> item = items.next();
                if (VERBS.contains(item.getKey())) {
                    checkOperation(item.getKey().toUpperCase() + " " + pathName, pathName, item.getValue(), found);
                }
            }
        }
        checkRequestBodies(document, found);
        checkResponseSchemas(document, found);
        checkExamples(document, "$", found);
        return found;
    }

    /** Todo corpo de requisição em JSON descreve cada propriedade; corpo livre (sem propriedades) fica de fora. */
    private static void checkRequestBodies(JsonNode document, List<String> found) {
        for (Map.Entry<String, JsonNode> route : operations(document).entrySet()) {
            JsonNode schema = route.getValue().path("requestBody").path("content").path(JSON).path("schema");
            JsonNode resolved = resolve(document, schema);
            Iterator<Map.Entry<String, JsonNode>> properties = resolved.path("properties").properties().iterator();
            while (properties.hasNext()) {
                Map.Entry<String, JsonNode> property = properties.next();
                if (blank(property.getValue().path("description")) && !property.getValue().has("$ref")) {
                    found.add(route.getKey() + ": propriedade " + property.getKey() + " do corpo sem descrição");
                }
            }
        }
    }

    /**
     * Propriedades dos tipos devolvidos em respostas 2xx JSON (e dos aninhados neles) sem descrição. Entra em
     * {@link #violations}; este método existe para quem quer só a lista das respostas.
     */
    public static List<String> responseGaps(JsonNode document) {
        List<String> found = new ArrayList<>();
        checkResponseSchemas(document, found);
        return found;
    }

    private static void checkResponseSchemas(JsonNode document, List<String> found) {
        java.util.Set<String> visited = new java.util.TreeSet<>();
        for (JsonNode op : operations(document).values()) {
            Iterator<Map.Entry<String, JsonNode>> responses = op.path("responses").properties().iterator();
            while (responses.hasNext()) {
                Map.Entry<String, JsonNode> response = responses.next();
                if (response.getKey().startsWith("2")) {
                    walk(document, response.getValue().path("content").path(JSON).path("schema"), "(inline)", visited, found);
                }
            }
        }
    }

    private static void walk(JsonNode document, JsonNode schema, String owner, java.util.Set<String> visited,
                             List<String> found) {
        if (schema.isMissingNode() || schema.isNull()) {
            return;
        }
        String ref = schema.path("$ref").asString("");
        if (!ref.isEmpty()) {
            if (visited.add(ref)) {
                walk(document, resolve(document, schema), ref.substring(ref.lastIndexOf('/') + 1), visited, found);
            }
            return;
        }
        Iterator<Map.Entry<String, JsonNode>> properties = schema.path("properties").properties().iterator();
        while (properties.hasNext()) {
            Map.Entry<String, JsonNode> property = properties.next();
            if (blank(property.getValue().path("description")) && !property.getValue().has("$ref")) {
                found.add("resposta " + owner + ": propriedade " + property.getKey() + " sem descrição");
            }
            walk(document, property.getValue(), owner, visited, found);
        }
        walk(document, schema.path("items"), owner, visited, found);
        walk(document, schema.path("additionalProperties"), owner, visited, found);
        for (JsonNode part : schema.path("allOf")) {
            walk(document, part, owner, visited, found);
        }
    }

    private static JsonNode resolve(JsonNode document, JsonNode schema) {
        String ref = schema.path("$ref").asString("");
        return ref.startsWith("#/") ? document.at(ref.substring(1)) : schema;
    }

    /** Nenhum exemplo do documento pode parecer um token ou uma chave real. */
    private static void checkExamples(JsonNode node, String where, List<String> found) {
        if (node.isObject()) {
            Iterator<Map.Entry<String, JsonNode>> it = node.properties().iterator();
            while (it.hasNext()) {
                Map.Entry<String, JsonNode> child = it.next();
                if (child.getKey().equals("example") && child.getValue().isString()
                        && SECRET_LOOKING.matcher(child.getValue().asString("")).find()) {
                    found.add(where + ": exemplo parece um segredo real");
                }
                checkExamples(child.getValue(), where + "/" + child.getKey(), found);
            }
        } else if (node.isArray()) {
            for (int i = 0; i < node.size(); i++) {
                checkExamples(node.get(i), where + "/" + i, found);
            }
        }
    }

    private static void checkOperation(String route, String path, JsonNode op, List<String> found) {
        if (blank(op.path("summary"))) {
            found.add(route + ": sem resumo");
        }
        if (blank(op.path("description"))) {
            found.add(route + ": sem descrição");
        }
        if (!op.has("tags") || op.get("tags").isEmpty()) {
            found.add(route + ": sem tag");
        }
        JsonNode responses = op.path("responses");
        if (responses.isEmpty()) {
            found.add(route + ": sem resposta");
            return;
        }
        checkSuccess(route, responses, found);
        checkParameters(route, op.path("parameters"), found);
        if (OUTSIDE_STANDARD_ERRORS.stream().anyMatch(path::startsWith)) {
            return;
        }
        if (path.contains("{") && !isApiError(responses.path("404"))) {
            found.add(route + ": sem 404 com formato de erro");
        }
        if (op.has("requestBody") && !isApiError(responses.path("400"))) {
            found.add(route + ": sem 400 com formato de erro");
        }
    }

    /** Toda resposta 2xx devolve conteúdo com tipo de mídia, menos 202 e 204 sem corpo; o JSON traz o esquema. */
    private static void checkSuccess(String route, JsonNode responses, List<String> found) {
        boolean anySuccess = false;
        Iterator<Map.Entry<String, JsonNode>> it = responses.properties().iterator();
        while (it.hasNext()) {
            Map.Entry<String, JsonNode> response = it.next();
            String code = response.getKey();
            if (!code.startsWith("2")) {
                continue;
            }
            anySuccess = true;
            JsonNode content = response.getValue().path("content");
            if (content.isEmpty()) {
                if (!code.equals("204") && !code.equals("202")) {
                    found.add(route + ": resposta " + code + " sem tipo de mídia");
                }
                continue;
            }
            JsonNode json = content.path(JSON);
            if (json.isMissingNode()) {
                continue;
            }
            if (!json.has("schema")) {
                found.add(route + ": resposta " + code + " em JSON sem esquema");
            }
        }
        if (!anySuccess && !route.contains(" /mcp/")) {
            found.add(route + ": sem resposta de sucesso");
        }
    }

    private static void checkParameters(String where, JsonNode parameters, List<String> found) {
        for (JsonNode parameter : parameters) {
            if (blank(parameter.path("description"))) {
                found.add(where + ": parâmetro " + parameter.path("name").asString("?") + " sem descrição");
            }
        }
    }

    private static boolean isApiError(JsonNode response) {
        JsonNode ref = response.path("content").path(JSON).path("schema").path("$ref");
        String name = ref.asString("");
        return name.endsWith("/ApiError") || name.endsWith("/ApiKeyError");
    }

    private static boolean blank(JsonNode node) {
        return !node.isString() || node.asString("").isBlank();
    }
}
