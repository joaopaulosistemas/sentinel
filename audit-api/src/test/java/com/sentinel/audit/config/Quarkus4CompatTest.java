package com.sentinel.audit.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.io.InputStream;
import java.util.Properties;
import org.junit.jupiter.api.Test;

/**
 * O Quarkus 4 mudou padrões do OpenTelemetry. Estas linhas mantêm o comportamento do Quarkus 3 que o overlay de
 * observabilidade (Collector em gRPC na 4317, métricas pelo Prometheus) espera.
 */
class Quarkus4CompatTest {

    private static Properties carrega() throws Exception {
        Properties p = new Properties();
        try (InputStream in = Quarkus4CompatTest.class.getResourceAsStream("/application.properties")) {
            assertNotNull(in, "application.properties não encontrado");
            p.load(in);
        }
        return p;
    }

    @Test
    void exportadorOtlpContinuaEmGrpc() throws Exception {
        assertEquals("${OTEL_EXPORTER_OTLP_PROTOCOL:grpc}", carrega().getProperty("quarkus.otel.exporter.otlp.protocol"));
    }

    @Test
    void amostragemContinuaEmCemPorCento() throws Exception {
        assertEquals("${OTEL_TRACES_SAMPLER:parentbased_always_on}", carrega().getProperty("quarkus.otel.traces.sampler"));
    }

    @Test
    void metricasSaemSoPeloMicrometer() throws Exception {
        Properties p = carrega();
        assertEquals("false", p.getProperty("quarkus.otel.metrics.enabled"));
        assertEquals("true", p.getProperty("quarkus.micrometer.enabled"));
    }
}
