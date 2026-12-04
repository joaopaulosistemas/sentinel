package com.sentinel.audit.config;

import io.quarkus.jackson.JsonMapperBuilderCustomizer;
import jakarta.inject.Singleton;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import tools.jackson.core.JsonGenerator;
import tools.jackson.databind.MapperFeature;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.ValueSerializer;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.module.SimpleModule;

/**
 * As datas do banco são {@code LocalDateTime} (horário do servidor, sem fuso). Na API elas saem com o deslocamento
 * explícito ({@code 2026-11-09T14:30:05Z}), para que o navegador e o CLI não as leiam como horário local.
 *
 * <p>Também mantém a ordem dos campos das respostas como no Jackson 2 (o Jackson 3 ordena alfabeticamente); os demais
 * padrões do Jackson 2 o próprio Quarkus 4 já restaura.
 */
@Singleton
public class JsonTimeZoneCustomizer implements JsonMapperBuilderCustomizer {

    @Override
    public void customize(JsonMapper.Builder builder) {
        builder.disable(MapperFeature.SORT_PROPERTIES_ALPHABETICALLY)
                .addModule(moduleFor(ZoneId.systemDefault()));
    }

    static SimpleModule moduleFor(ZoneId zone) {
        SimpleModule module = new SimpleModule("sentinel-local-date-time-offset");
        module.addSerializer(LocalDateTime.class, new ValueSerializer<>() {
            @Override
            public void serialize(LocalDateTime value, JsonGenerator gen, SerializationContext ctxt) {
                gen.writeString(DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(value.atZone(zone)));
            }
        });
        return module;
    }
}
