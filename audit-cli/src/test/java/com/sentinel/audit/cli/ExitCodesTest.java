package com.sentinel.audit.cli;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/** O contrato dos códigos de saída com o pipeline. */
class ExitCodesTest {

    private static final ObjectMapper M = new ObjectMapper();

    private static JsonNode json(String s) throws Exception {
        return M.readTree(s);
    }

    private static AuditCli.CliArgs args(boolean severityExitCodes, boolean allowIncomplete) {
        AuditCli.CliArgs a = new AuditCli.CliArgs();
        a.severityExitCodes = severityExitCodes;
        a.allowIncomplete = allowIncomplete;
        return a;
    }

    @Test
    void cadaSeveridadeTemSeuCodigo() {
        assertEquals(13, ExitCodes.forSeverity("CRITICAL"));
        assertEquals(12, ExitCodes.forSeverity("HIGH"));
        assertEquals(11, ExitCodes.forSeverity("MEDIUM"));
        assertEquals(10, ExitCodes.forSeverity("LOW"));
        assertEquals(ExitCodes.GATE_FAILED, ExitCodes.forSeverity("INFO"));      // INFO nunca é limite de falha
        assertEquals(ExitCodes.GATE_FAILED, ExitCodes.forSeverity(null));
        assertEquals(ExitCodes.GATE_FAILED, ExitCodes.forSeverity("ESQUISITO"));
    }

    @Test
    void codigosPorSeveridadeNaoColidemComOsDeErro() {
        Set<Integer> fixos = Set.of(ExitCodes.OK, ExitCodes.GATE_FAILED, ExitCodes.ERROR, ExitCodes.TIMEOUT, ExitCodes.INCOMPLETE);
        Set<Integer> porSeveridade = Stream.of("LOW", "MEDIUM", "HIGH", "CRITICAL")
                .map(ExitCodes::forSeverity).collect(Collectors.toSet());
        assertEquals(4, porSeveridade.size());
        porSeveridade.forEach(c -> assertFalse(fixos.contains(c), "colide: " + c));
        porSeveridade.forEach(c -> assertTrue(c > 9 && c < 126, "fora da faixa segura do shell: " + c));
    }

    @Test
    void piorSeveridadeIgnoraSombraSuprimidoEOQueFicaAbaixoDoLimite() throws Exception {
        JsonNode f = json("""
                [{"severity":"CRITICAL","shadow":true},
                 {"severity":"CRITICAL","status":"SUPPRESSED"},
                 {"severity":"MEDIUM","status":"OPEN"},
                 {"severity":"HIGH","status":"OPEN"},
                 {"severity":"INFO"}]
                """);
        assertEquals("HIGH", ExitCodes.worstAtLeast(f, "MEDIUM"));
        assertEquals("HIGH", ExitCodes.worstAtLeast(f, "HIGH"));
        assertNull(ExitCodes.worstAtLeast(f, "CRITICAL"));                       // os críticos não contam
        assertNull(ExitCodes.worstAtLeast(null, "LOW"));
        assertNull(ExitCodes.worstAtLeast(json("[]"), "LOW"));
    }

    @Test
    void worseEscolheAMaisGrave() {
        assertEquals("CRITICAL", ExitCodes.worse("HIGH", "CRITICAL"));
        assertEquals("CRITICAL", ExitCodes.worse("CRITICAL", "LOW"));
        assertEquals("LOW", ExitCodes.worse(null, "LOW"));
        assertEquals("LOW", ExitCodes.worse("LOW", null));
        assertNull(ExitCodes.worse(null, null));
    }

    @Test
    void semAOpcaoTodaReprovacaoContinuaSendoUm() throws Exception {
        JsonNode ok = json("{\"status\":\"COMPLETED\"}");
        assertEquals(1, AuditCli.exitCode(args(false, false), true, "CRITICAL", ok));
        assertEquals(0, AuditCli.exitCode(args(false, false), false, null, ok));
    }

    @Test
    void comAOpcaoAReprovacaoPorAchadoDizASeveridadeEPrevaleceSobreOUm() throws Exception {
        JsonNode ok = json("{\"status\":\"COMPLETED\"}");
        assertEquals(13, AuditCli.exitCode(args(true, false), true, "CRITICAL", ok));
        assertEquals(10, AuditCli.exitCode(args(true, false), true, "LOW", ok));
        assertEquals(1, AuditCli.exitCode(args(true, false), true, null, ok));    // reprovou só pela nota
        assertEquals(0, AuditCli.exitCode(args(true, false), false, null, ok));
    }

    @Test
    void incompletoSoValeQuandoNadaReprovou() throws Exception {
        JsonNode incompleto = json("{\"status\":\"COMPLETED\",\"incomplete\":true}");
        assertEquals(4, AuditCli.exitCode(args(true, false), false, null, incompleto));
        assertEquals(0, AuditCli.exitCode(args(true, true), false, null, incompleto));
        assertEquals(12, AuditCli.exitCode(args(true, false), true, "HIGH", incompleto));
        assertEquals(1, AuditCli.exitCode(args(false, false), true, "HIGH", incompleto));
    }

    @Test
    void todoCodigoTemDescricao() {
        for (int c : new int[] {0, 1, 2, 3, 4, 10, 11, 12, 13}) {
            assertFalse(ExitCodes.describe(c).startsWith("código "), "sem descrição: " + c);
        }
        assertEquals("código 99", ExitCodes.describe(99));
    }

    @Test
    void severityExitCodesELidoNaLinhaDeComandoSemValor() {
        AuditCli.CliArgs a = AuditCli.parse(new String[] {"--severity-exit-codes", "--system-id", "1", "--allow-incomplete"});
        assertTrue(a.severityExitCodes);
        assertTrue(a.allowIncomplete);
        assertEquals("1", a.systemId);
        assertFalse(AuditCli.parse(new String[] {"--system-id", "1"}).severityExitCodes);   // padrão: desligado
    }
}
