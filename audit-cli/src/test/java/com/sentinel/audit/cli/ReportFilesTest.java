package com.sentinel.audit.cli;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReportFilesTest {

    private static final ObjectMapper M = new ObjectMapper();
    private static final String FINDINGS = "[{\"ruleId\":\"r1\",\"severity\":\"HIGH\",\"category\":\"SECURITY\",\"title\":\"t\",\"filePath\":\"A.java\",\"lineNumber\":3}]";

    @Test
    void gravaSoOsRelatoriosPedidosCriandoAsPastas(@TempDir Path dir) throws Exception {
        AuditCli.CliArgs args = new AuditCli.CliArgs();
        args.sarifFile = dir.resolve("saida/sub/resultado.sarif").toString();
        args.jsonFile = dir.resolve("achados.json").toString();
        JsonNode findings = M.readTree(FINDINGS);

        ReportFiles.writeAll(args, findings, 7L, M);

        assertTrue(Files.readString(dir.resolve("saida/sub/resultado.sarif")).contains("\"version\""));
        assertEquals(findings, M.readTree(Files.readString(dir.resolve("achados.json"))));
        assertFalse(Files.exists(dir.resolve("junit.xml")), "o que não foi pedido não é gravado");
    }
}
