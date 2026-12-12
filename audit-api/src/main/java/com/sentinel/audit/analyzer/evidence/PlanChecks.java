package com.sentinel.audit.analyzer.evidence;

import com.sentinel.audit.config.JsonMappers;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import com.sentinel.audit.model.AuditRun;
import com.sentinel.audit.model.Category;
import com.sentinel.audit.model.Finding;
import com.sentinel.audit.model.Severity;
import java.util.ArrayList;
import java.util.List;

/**
 * Lê planos de execução salvos ({@code EXPLAIN (ANALYZE, BUFFERS, FORMAT JSON)}) e aponta os pontos que mais custam:
 * varredura sequencial que descarta quase tudo, ordenação em disco, estimativa errada e tempo total alto.
 */
final class PlanChecks {

    private static final double HIGH_TIME_MS = 5000;
    private static final double HIGH_REMOVED_ROWS = 10_000_000;
    private static final double MIN_ESTIMATE_ROWS = 10_000;


    private static final ObjectMapper MAPPER = JsonMappers.padrao();
    static final double SLOW_MS = 1000;
    static final double REMOVED_ROWS = 100_000;
    static final double ESTIMATE_FACTOR = 100;

    private PlanChecks() {
    }

    /** Versão tolerante: JSON inválido não gera achado. Quem precisa saber da falha usa {@link #parse} e a outra {@code run}. */
    static List<Finding> run(String json, String file, AuditRun run) {
        JsonNode root;
        try {
            root = parse(json);
        } catch (IllegalArgumentException e) {
            return new ArrayList<>();
        }
        return run(root, file, run);
    }

    /** Lê o plano; JSON inválido lança {@link IllegalArgumentException} para o arquivo não constar como lido. */
    static JsonNode parse(String json) {
        try {
            return MAPPER.readTree(json);
        } catch (Exception e) {
            throw new IllegalArgumentException("plano JSON inválido: " + e.getMessage(), e);
        }
    }

    static List<Finding> run(JsonNode root, String file, AuditRun run) {
        List<Finding> out = new ArrayList<>();
        JsonNode first = root.isArray() && !root.isEmpty() ? root.get(0) : root;
        JsonNode plan = first.path("Plan");
        if (plan.isMissingNode()) {
            return out;
        }
        double time = first.path("Execution Time").asDouble(0);
        if (time >= SLOW_MS) {
            out.add(Ev.finding(run, new Ev.Kind(Category.PERFORMANCE, time >= HIGH_TIME_MS ? Severity.HIGH : Severity.MEDIUM, "evidencia-plano-lento"), new Ev.Where(file, 1, null), "Consulta do plano levou " + Ev.fmt(time) + " ms (" + file + ")", "O plano salvo em " + file + " executou em " + Ev.fmt(time) + " ms. Os pontos que mais custam estão "
                            + "listados nos outros achados deste arquivo; comece pelo nó de maior tempo."));
        }
        walk(plan, file, run, out);
        return out;
    }

    /** O nó do plano com o que quase toda verificação precisa dele. */
    private record Node(JsonNode json, String type, String relation, double loops) { }

    /** Onde os achados vão: arquivo do plano, execução e lista de saída. */
    private record Sink(String file, AuditRun run, List<Finding> out) { }

    private static void walk(JsonNode node, String file, AuditRun run, List<Finding> out) {
        Node n = new Node(node, node.path("Node Type").asString(""), node.path("Relation Name").asString(""),
                Math.max(1, node.path("Actual Loops").asDouble(1)));
        Sink sink = new Sink(file, run, out);
        sequentialScan(n, sink);
        diskSort(n, sink);
        diskHash(n, sink);
        badEstimate(n, sink);
        for (JsonNode child : node.path("Plans")) {
            walk(child, file, run, out);
        }
    }

    private static void sequentialScan(Node n, Sink sink) {
        JsonNode node = n.json();
        String type = n.type();
        String relation = n.relation();
        String file = sink.file();
        AuditRun run = sink.run();
        List<Finding> out = sink.out();
        double removed = node.path("Rows Removed by Filter").asDouble(0) * n.loops();
        String filter = node.path("Filter").asString("");

        if (type.equals("Seq Scan") && removed >= REMOVED_ROWS) {
            out.add(Ev.finding(run, new Ev.Kind(Category.PERFORMANCE, removed >= HIGH_REMOVED_ROWS ? Severity.HIGH : Severity.MEDIUM, "evidencia-plano-varredura-sequencial"), new Ev.Where(file, 1, filter), "Varredura sequencial em " + relation + " descartou " + Ev.fmt(removed) + " linhas", "O plano lê a tabela " + relation + " inteira e joga fora " + Ev.fmt(removed) + " linhas pelo filtro ("
                            + filter + "). Um índice nas colunas do filtro evita ler tudo."));
        }
    }

    private static void diskSort(Node n, Sink sink) {
        JsonNode node = n.json();
        String type = n.type();
        String file = sink.file();
        AuditRun run = sink.run();
        List<Finding> out = sink.out();
        String sortMethod = node.path("Sort Method").asString("");
        if (type.equals("Sort") && sortMethod.toLowerCase(java.util.Locale.ROOT).contains("external")) {
            out.add(Ev.finding(run, new Ev.Kind(Category.PERFORMANCE, Severity.MEDIUM, "evidencia-plano-ordenacao-em-disco"), new Ev.Where(file, 1, node.path("Sort Key").toString()), "Ordenação em disco (" + node.path("Sort Space Used").asLong(0) + " kB)", "A ordenação não coube em work_mem e usou disco (" + sortMethod + "). Um índice na ordem pedida, um "
                            + "LIMIT, ou mais work_mem para esta consulta evitam isso."));
        }
    }

    private static void diskHash(Node n, Sink sink) {
        JsonNode node = n.json();
        String file = sink.file();
        AuditRun run = sink.run();
        List<Finding> out = sink.out();
        if (node.path("Hash Batches").asInt(1) > 1) {
            out.add(Ev.finding(run, new Ev.Kind(Category.PERFORMANCE, Severity.LOW, "evidencia-plano-hash-em-disco"), new Ev.Where(file, 1, null), "Junção por hash dividida em " + node.path("Hash Batches").asInt(0) + " lotes", "A tabela hash não coube em work_mem e foi dividida em lotes, gravando em disco. Reduza as linhas "
                            + "que entram na junção ou aumente work_mem."));
        }
    }

    private static void badEstimate(Node n, Sink sink) {
        JsonNode node = n.json();
        String type = n.type();
        String relation = n.relation();
        double loops = n.loops();
        String file = sink.file();
        AuditRun run = sink.run();
        List<Finding> out = sink.out();
        double planned = node.path("Plan Rows").asDouble(0);
        double actual = node.path("Actual Rows").asDouble(-1);
        if (actual >= 0 && type.length() > 0 && !type.equals("Limit")) {
            double a = actual * loops;
            double hi = Math.max(planned, a);
            double lo = Math.max(1, Math.min(planned, a));
            if (hi >= MIN_ESTIMATE_ROWS && hi / lo >= ESTIMATE_FACTOR) {
                out.add(Ev.finding(run, new Ev.Kind(Category.PERFORMANCE, Severity.LOW, "evidencia-plano-estimativa-errada"), new Ev.Where(file, 1, null), "Estimativa de linhas errada em " + type + (relation.isEmpty() ? "" : " (" + relation + ")"), "O planejador previu " + Ev.fmt(planned) + " linhas e vieram " + Ev.fmt(a) + ". Estatísticas "
                                + "desatualizadas levam a planos ruins: rode ANALYZE, aumente o alvo de estatísticas da "
                                + "coluna ou crie estatísticas estendidas."));
            }
        }
    }
}
