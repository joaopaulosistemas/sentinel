package com.sentinel.audit.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

class OffsetDateTimeSerializerTest {

    private static ObjectMapper mapper(ZoneId zone) {
        return JsonMapper.builder().addModule(JsonTimeZoneCustomizer.moduleFor(zone)).build();
    }

    @Test
    void dataSemFusoSaiComODeslocamentoDoServidor() {
        String json = mapper(ZoneOffset.UTC).writeValueAsString(LocalDateTime.of(2026, 11, 9, 14, 30, 5));
        assertEquals("\"2026-11-09T14:30:05Z\"", json);
    }

    @Test
    void respeitaOFusoConfigurado() {
        String json = mapper(ZoneId.of("America/Sao_Paulo")).writeValueAsString(LocalDateTime.of(2026, 11, 9, 14, 30, 5));
        assertEquals("\"2026-11-09T14:30:05-03:00\"", json);
    }

    @Test
    void oTextoGeradoRepresentaOMesmoInstante() {
        String json = mapper(ZoneId.of("America/Sao_Paulo")).writeValueAsString(LocalDateTime.of(2026, 11, 9, 14, 30, 5));
        OffsetDateTime parsed = OffsetDateTime.parse(json.replace("\"", ""));
        assertTrue(parsed.toInstant().equals(java.time.Instant.parse("2026-11-09T17:30:05Z")));
    }

    record Resposta(String zeta, String alfa, LocalDateTime em) {}

    @Test
    void customizerDoQuarkusMantemOrdemDosCamposEFormatoDaData() {
        JsonMapper.Builder builder = JsonMapper.builder();
        new JsonTimeZoneCustomizer().customize(builder);
        String json = builder.build().writeValueAsString(new Resposta("z", "a", LocalDateTime.of(2026, 11, 9, 14, 30, 5)));
        assertTrue(json.indexOf("\"zeta\"") < json.indexOf("\"alfa\""), json);
        assertTrue(json.contains("\"em\":\"2026-11-09T14:30:05"), json);
    }
}
