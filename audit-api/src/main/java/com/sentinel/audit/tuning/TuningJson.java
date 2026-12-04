package com.sentinel.audit.tuning;

import com.sentinel.audit.config.JsonMappers;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;
import com.sentinel.audit.model.Severity;
import com.sentinel.audit.pack.ProfileLoader;
import com.sentinel.audit.pack.RuleOverride;
import com.sentinel.audit.pack.SystemTuning;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Lê e escreve {@link SystemTuning} como JSON, validando tudo que vem de fora. */
public final class TuningJson {

    private static final int ID_MAX_CHARS = 200;
    private static final int MAX_WEIGHT_VALUE = 100000;
    private static final int PATH_MAX_CHARS = 200;
    private static final int PATH_ERROR_PREVIEW_CHARS = 60;


    private static final ObjectMapper MAPPER = JsonMappers.padrao();
    public static final int MAX_RULES = 200;

    private TuningJson() {}

    public static String write(SystemTuning t) {
        ObjectNode n = MAPPER.createObjectNode();
        ArrayNode rules = n.putArray("rules");
        t.rules().forEach((id, o) -> {
            ObjectNode r = rules.addObject();
            r.put("id", id);
            if (o.severity() != null) {
                r.put("severity", o.severity().name());
            }
            r.put("disabled", o.disabled());
            if (o.shadow() != null) {
                r.put("shadow", o.shadow());
            }
        });
        ObjectNode th = n.putObject("thresholds");
        t.thresholds().forEach(th::put);
        strings(n.putArray("enablePacks"), t.enablePacks());
        strings(n.putArray("disablePacks"), t.disablePacks());
        strings(n.putArray("disableAnalyzers"), t.disableAnalyzers());
        if (!t.ignorePaths().isEmpty()) {
            t.ignorePaths().forEach(n.putArray("ignorePaths")::add);
        }
        if (!t.disableSides().isEmpty()) {
            t.disableSides().stream().sorted().forEach(n.putArray("disableSides")::add);
        }
        return n.toString();
    }

    /** @throws IllegalArgumentException com mensagem em português quando algo é inválido */
    public static SystemTuning read(String json) {
        if (json == null || json.isBlank()) {
            return SystemTuning.EMPTY;
        }
        try {
            return parse(MAPPER.readTree(json));
        } catch (tools.jackson.core.JacksonException e) {
            throw new IllegalArgumentException("Ajustes ilegíveis", e);
        }
    }

    public static SystemTuning parse(JsonNode n) {
        if (n == null || !n.isObject()) {
            throw new IllegalArgumentException("Corpo inválido");
        }
        Map<String, RuleOverride> rules = parseRules(n.path("rules"));
        Map<String, Integer> limits = parseLimits(n.path("thresholds"));
        Set<String> enable = strings(n.path("enablePacks"));
        Set<String> disable = strings(n.path("disablePacks"));
        if (enable.stream().anyMatch(disable::contains)) {
            throw new IllegalArgumentException("Um pacote não pode ser ligado e desligado ao mesmo tempo");
        }
        return new SystemTuning(rules, limits, enable, disable, strings(n.path("disableAnalyzers")), paths(n.path("ignorePaths")),
                sides(n.path("disableSides")));
    }

    /** Só {@code back} e {@code front}; desligar os dois deixaria só o que é comum, então é recusado. */
    private static Set<String> sides(JsonNode n) {
        Set<String> out = new LinkedHashSet<>();
        for (JsonNode s : n) {
            String side = s.asString("").trim().toLowerCase(Locale.ROOT);
            if (!side.equals("back") && !side.equals("front")) {
                throw new IllegalArgumentException("Lado desconhecido: " + side + " (use back ou front)");
            }
            out.add(side);
        }
        if (out.size() > 1) {
            throw new IllegalArgumentException("Não dá para desligar os dois lados: deixaria só o que é comum. Desligue um só.");
        }
        return out;
    }

    private static Map<String, RuleOverride> parseRules(JsonNode rs) {
        if (rs.size() > MAX_RULES) {
            throw new IllegalArgumentException("No máximo " + MAX_RULES + " ajustes de regra por sistema");
        }
        Map<String, RuleOverride> rules = new LinkedHashMap<>();
        for (JsonNode r : rs) {
            String id = r.path("id").asString("").trim().toLowerCase(Locale.ROOT);
            if (id.isEmpty() || id.length() > ID_MAX_CHARS || !id.matches("[a-z0-9_.*:/\\-]+")) {
                throw new IllegalArgumentException("Id de regra inválido: " + id);
            }
            Severity sev = ruleSeverity(r.path("severity"), id);
            boolean disabled = r.path("disabled").asBoolean(false);
            Boolean shadow = r.path("shadow").isBoolean() ? r.path("shadow").asBoolean(false) : null;
            if (sev == null && !disabled && shadow == null) {
                continue; // ajuste sem efeito não conta
            }
            rules.put(id, new RuleOverride(sev, disabled, shadow));
        }
        return rules;
    }

    /** Severidade do ajuste; ausente, nula ou em branco vale "a do perfil" ({@code null}). */
    private static Severity ruleSeverity(JsonNode node, String ruleId) {
        if (node.isMissingNode() || node.isNull() || node.asString("").isBlank()) {
            return null;
        }
        try {
            return Severity.valueOf(node.asString("").toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Severidade inválida em " + ruleId + ": " + node.asString(""), e);
        }
    }

    private static Map<String, Integer> parseLimits(JsonNode thresholds) {
        Map<String, Integer> limits = new LinkedHashMap<>();
        thresholds.properties().iterator().forEachRemaining(e -> {
            if (!ProfileLoader.KNOWN_THRESHOLDS.contains(e.getKey())) {
                throw new IllegalArgumentException("Limite desconhecido: " + e.getKey());
            }
            if (!e.getValue().isInt() || e.getValue().asInt(0) < 1 || e.getValue().asInt(0) > MAX_WEIGHT_VALUE) {
                throw new IllegalArgumentException("Limite " + e.getKey() + ": use um inteiro entre 1 e 100000");
            }
            limits.put(e.getKey(), e.getValue().asInt(0));
        });
        return limits;
    }

    public static final int MAX_IGNORE_PATHS = 50;

    /** Padrões de caminho: texto livre curto, sem quebra de linha nem {@code ..}; mantém a ordem digitada. */
    private static Set<String> paths(JsonNode n) {
        Set<String> out = new LinkedHashSet<>();
        for (JsonNode x : n) {
            String s = x.asString("").trim();
            if (s.isEmpty()) {
                continue;
            }
            if (s.length() > PATH_MAX_CHARS || s.chars().anyMatch(Character::isISOControl) || s.contains("..")) {
                throw new IllegalArgumentException("Caminho ignorado inválido: " + (s.length() > PATH_ERROR_PREVIEW_CHARS ? s.substring(0, PATH_ERROR_PREVIEW_CHARS) + "…" : s));
            }
            out.add(s);
        }
        if (out.size() > MAX_IGNORE_PATHS) {
            throw new IllegalArgumentException("No máximo " + MAX_IGNORE_PATHS + " caminhos ignorados por sistema");
        }
        return out;
    }

    private static void strings(ArrayNode out, Set<String> in) {
        in.stream().sorted().forEach(out::add);
    }

    private static Set<String> strings(JsonNode n) {
        Set<String> out = new LinkedHashSet<>();
        for (JsonNode x : n) {
            String s = x.asString("").trim();
            if (!s.isEmpty() && s.length() <= 100) {
                out.add(s);
            }
        }
        if (out.size() > 100) {
            throw new IllegalArgumentException("Lista grande demais");
        }
        return out;
    }
}
