package com.sentinel.audit.cli;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SeveritiesTest {

    private static final ObjectMapper M = new ObjectMapper();

    @Test
    void ordemVaiDeInfoAteCritical() {
        assertTrue(Severities.rank("CRITICAL") > Severities.rank("HIGH"));
        assertTrue(Severities.rank("HIGH") > Severities.rank("MEDIUM"));
        assertTrue(Severities.rank("MEDIUM") > Severities.rank("LOW"));
        assertTrue(Severities.rank("LOW") > Severities.rank("INFO"));
        assertEquals(0, Severities.rank("DESCONHECIDA"));
    }

    @Test
    void modoSombraESuprimidosNaoContam() throws Exception {
        JsonNode sombra = M.readTree("{\"severity\":\"HIGH\",\"shadow\":true}");
        JsonNode suprimido = M.readTree("{\"severity\":\"HIGH\",\"status\":\"SUPPRESSED\"}");
        JsonNode normal = M.readTree("{\"severity\":\"HIGH\"}");
        assertFalse(Severities.counts(sombra));
        assertFalse(Severities.counts(suprimido));
        assertTrue(Severities.counts(normal));
    }

    @Test
    void contaSoOQuePassaDoMinimo() throws Exception {
        JsonNode achados = M.readTree("[{\"severity\":\"CRITICAL\"},{\"severity\":\"MEDIUM\"},{\"severity\":\"LOW\"},{\"severity\":\"HIGH\",\"shadow\":true}]");
        assertEquals(2, Severities.countAtLeast(achados, "MEDIUM"));
        assertEquals(0, Severities.countAtLeast(null, "LOW"));
    }
}
