package com.sentinel.audit.cli;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sentinel.audit.cli.AuditCli.CliArgs;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** Grava os relatórios pedidos na linha de comando (SARIF, JUnit, GitLab Code Quality, JSON e comentário de PR). */
final class ReportFiles {

    private ReportFiles() { }

    static void writeAll(CliArgs args, JsonNode findings, long auditRunId, ObjectMapper objectMapper) throws Exception {
        if (args.sarifFile != null) {
            write(args.sarifFile, SarifWriter.write(findings, "1.0.0"));
        }
        if (args.junitFile != null) {
            write(args.junitFile, JUnitWriter.write(findings, "Sentinel Audit #" + auditRunId));
        }
        if (args.gitlabCodeQualityFile != null) {
            write(args.gitlabCodeQualityFile, CodeQualityWriter.write(findings));
        }
        if (args.jsonFile != null) {
            write(args.jsonFile, objectMapper.writerWithDefaultPrettyPrinter().writeValueAsString(findings));
        }
        if (args.prCommentFile != null) {
            write(args.prCommentFile, MarkdownWriter.write(findings, "Sentinel Audit #" + auditRunId, args.baseRef));
        }
    }

    private static void write(String file, String content) throws Exception {
        Path path = Path.of(file).toAbsolutePath();
        if (path.getParent() != null) {
            Files.createDirectories(path.getParent());
        }
        Files.writeString(path, content, StandardCharsets.UTF_8);
        System.out.println("Relatório gravado em " + path);
    }
}
