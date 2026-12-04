package com.sentinel.audit.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/** O mapper compartilhado precisa se comportar como o Jackson 2 que o Sentinel usava antes do Quarkus 4. */
class JsonMappersTest {

    private final JsonMapper mapper = JsonMappers.padrao();

    record Ordem(String zeta, String alfa) {}

    record ComPrimitivo(int quantidade, boolean ativo) {}

    record ComData(LocalDateTime em) {}

    static class Vazio {}

    @Test
    void mesmaInstanciaEmTodaChamada() {
        assertSame(mapper, JsonMappers.padrao());
    }

    @Test
    void camposSaemNaOrdemDeclaradaENaoEmOrdemAlfabetica() {
        assertEquals("{\"zeta\":\"z\",\"alfa\":\"a\"}", mapper.writeValueAsString(new Ordem("z", "a")));
    }

    @Test
    void nullEmPrimitivoViraValorPadrao() {
        ComPrimitivo lido = mapper.readValue("{\"quantidade\":null,\"ativo\":null}", ComPrimitivo.class);
        assertEquals(0, lido.quantidade());
        assertEquals(false, lido.ativo());
    }

    @Test
    void sobraDepoisDoJsonNaoDerrubaALeitura() {
        assertEquals("v", mapper.readTree("{\"k\":\"v\"} lixo").path("k").asString(""));
    }

    @Test
    void propriedadeDesconhecidaFalhaComoNoJackson2() {
        assertThrows(JacksonException.class, () -> mapper.readValue("{\"zeta\":\"z\",\"alfa\":\"a\",\"x\":1}", Ordem.class));
    }

    @Test
    void beanVazioFalhaNaEscritaComoNoJackson2() {
        assertThrows(JacksonException.class, () -> mapper.writeValueAsString(new Vazio()));
    }

    @Test
    void dataSaiComoNumerosEVoltaIgual() {
        LocalDateTime em = LocalDateTime.of(2026, 11, 9, 14, 30, 5);
        String json = mapper.writeValueAsString(new ComData(em));
        assertTrue(json.startsWith("{\"em\":[2026,11,9,14,30,5"), json);
        assertEquals(em, mapper.readValue(json, ComData.class).em());
    }

    @Test
    void ajusteExtraPorCimaDosPadroes() {
        JsonMapper tolerante = JsonMappers.compativelComJackson2(JsonMapper.builder())
                .disable(tools.jackson.databind.DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                .build();
        assertEquals("z", tolerante.readValue("{\"zeta\":\"z\",\"alfa\":\"a\",\"x\":1}", Ordem.class).zeta());
    }
}
