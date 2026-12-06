package com.sentinel.audit.resource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import jakarta.ws.rs.core.Response;
import java.sql.SQLException;
import java.util.Map;
import org.junit.jupiter.api.Test;

class HealthResourceTest {

    private static HealthResource recurso(DatabaseProbe sonda) {
        return new HealthResource(sonda, "2.5.0");
    }

    @Test
    void readyDevolve200ComBancoDisponivel() {
        Response r = recurso(() -> { }).ready();
        assertEquals(200, r.getStatus());
        Map<?, ?> corpo = (Map<?, ?>) r.getEntity();
        assertEquals("UP", corpo.get("status"));
        assertEquals(Map.of("database", "UP"), corpo.get("checks"));
    }

    @Test
    void readyDevolve503ComBancoIndisponivel() {
        Response r = recurso(() -> { throw new SQLException("connection refused"); }).ready();
        assertEquals(503, r.getStatus());
        Map<?, ?> corpo = (Map<?, ?>) r.getEntity();
        assertEquals("DOWN", corpo.get("status"));
        assertEquals(Map.of("database", "DOWN"), corpo.get("checks"));
    }

    @Test
    void readyNaoVazaMensagemDeExcecaoNemStringDeConexao() {
        Response r = recurso(() -> {
            throw new SQLException("FATAL: password authentication failed for jdbc:postgresql://10.0.0.5:5432/sentinel");
        }).ready();
        String texto = String.valueOf(r.getEntity());
        assertFalse(texto.contains("jdbc"));
        assertFalse(texto.contains("password"));
        assertFalse(texto.contains("10.0.0.5"));
        assertFalse(texto.contains("SQLException"));
    }

    @Test
    void readyTrataRuntimeExceptionDaSondaComo503() {
        assertEquals(503, recurso(() -> { throw new IllegalStateException("pool fechado"); }).ready().getStatus());
    }

    @Test
    void healthContinuaUpSemConsultarOBancoEComVersaoConfigurada() {
        Map<String, Object> corpo = recurso(() -> { throw new SQLException("fora"); }).health();
        assertEquals("UP", corpo.get("status"));
        assertEquals("2.5.0", corpo.get("version"));
        assertTrue(corpo.containsKey("timestamp"));
        assertEquals(3, corpo.size());
    }
}
