package com.sentinel.audit.config;

import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.MapperFeature;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.cfg.DateTimeFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * Mapper JSON do código que não recebe o mapper do Quarkus por injeção (analisadores, armazenamento, testes).
 *
 * <p>O Quarkus 4 trouxe o Jackson 3, que mudou padrões. Aqui eles voltam a ser os do Jackson 2, para que a migração
 * não altere o JSON gravado no banco nem o que se lê das ferramentas externas:
 * <ul>
 *   <li>campos na ordem em que estão declarados (o Jackson 3 ordena alfabeticamente);</li>
 *   <li>{@code null} em campo primitivo vira o valor padrão, e sobra depois do JSON não derruba a leitura;</li>
 *   <li>propriedade desconhecida falha a leitura de objetos (quem quer o contrário desliga, como o InsightsService);</li>
 *   <li>bean vazio falha a escrita;</li>
 *   <li>datas como números (o formato já gravado no progresso das auditorias).</li>
 * </ul>
 * O {@link JsonMapper} é imutável e seguro entre threads.
 */
public final class JsonMappers {

    private static final JsonMapper PADRAO = compativelComJackson2(JsonMapper.builder()).build();

    private JsonMappers() {}

    /** Mapper compartilhado com os padrões do Jackson 2. */
    public static JsonMapper padrao() {
        return PADRAO;
    }

    /** Aplica os padrões do Jackson 2 a um builder (para quem precisa de um ajuste a mais). */
    public static JsonMapper.Builder compativelComJackson2(JsonMapper.Builder builder) {
        return builder
                .disable(MapperFeature.SORT_PROPERTIES_ALPHABETICALLY)
                .disable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
                .disable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                .enable(SerializationFeature.FAIL_ON_EMPTY_BEANS)
                .enable(DateTimeFeature.WRITE_DATES_AS_TIMESTAMPS);
    }
}
