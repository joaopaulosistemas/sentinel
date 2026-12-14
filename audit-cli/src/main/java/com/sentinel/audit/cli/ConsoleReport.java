package com.sentinel.audit.cli;

import com.fasterxml.jackson.databind.JsonNode;
import com.sentinel.audit.cli.AuditCli.CliArgs;

/** Texto que a CLI escreve no terminal: cabeçalho da execução e resumo da auditoria (o stdout é o produto da CLI). */
final class ConsoleReport {

    private ConsoleReport() { }

    static void header(CliArgs args) {
        System.out.println("=== Sentinel Audit CLI ===");
        System.out.printf("API:    %s%n", args.apiUrl);
        System.out.printf("Repo:   %s%n", args.repo != null ? args.repo : "(cadastrado no sistema)");
        System.out.printf("Branch: %s%n", args.branch);
        System.out.printf("System: %s%n", args.systemId);
        System.out.println();
    }

    static void summary(JsonNode result) {
        System.out.println("\n========== RESUMO DA AUDITORIA ==========");
        System.out.printf("Sistema:     %s%n", result.path("systemName").asText());
        System.out.printf("Branch:      %s%n", result.path("branch").asText());
        System.out.printf("Status:      %s%n", result.path("status").asText());
        System.out.printf("Início:      %s%n", result.path("startedAt").asText());
        System.out.printf("Conclusão:   %s%n", result.path("completedAt").asText());

        JsonNode riskScore = result.path("riskScore");
        if (!riskScore.isMissingNode()) {
            System.out.println("\n--- Score de Risco ---");
            System.out.printf("  Geral:          %.2f%n", riskScore.path("overall").asDouble());
            System.out.printf("  Segurança:      %.2f%n", riskScore.path("security").asDouble());
            System.out.printf("  Qualidade:      %.2f%n", riskScore.path("quality").asDouble());
            System.out.printf("  Arquitetura:    %.2f%n", riskScore.path("architecture").asDouble());
            System.out.printf("  Dependências:   %.2f%n", riskScore.path("dependencies").asDouble());
            System.out.printf("  Observabilidade:%.2f%n", riskScore.path("observability").asDouble());
            if (riskScore.hasNonNull("performance")) {
                System.out.printf("  Desempenho:     %.2f%n", riskScore.path("performance").asDouble());
            }
        }

        JsonNode summary = result.path("findingsSummary");
        if (!summary.isMissingNode()) {
            System.out.println("\n--- Findings por Severidade ---");
            printSeverityCount(summary, "CRITICAL");
            printSeverityCount(summary, "HIGH");
            printSeverityCount(summary, "MEDIUM");
            printSeverityCount(summary, "LOW");
            printSeverityCount(summary, "INFO");
        }
        System.out.println("=========================================");
    }

    private static void printSeverityCount(JsonNode summary, String severity) {
        long count = summary.path(severity).asLong(0);
        System.out.printf("  %-10s %d%n", severity + ":", count);
    }
}
