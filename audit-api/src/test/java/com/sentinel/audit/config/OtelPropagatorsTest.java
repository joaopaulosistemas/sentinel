package com.sentinel.audit.config;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStream;
import java.util.Properties;
import org.junit.jupiter.api.Test;

/**
 * A CVE-2026-118259 (ReDoS em W3CTraceContextPropagator.extract) está corrigida no OpenTelemetry 1.67.0, que veio com o
 * Quarkus 4. A API voltou ao padrão ({@code tracecontext,baggage}) e continua traces de outros serviços.
 *
 * <p>Este teste trava a volta da falha: se um downgrade trouxer OpenTelemetry anterior a 1.67.0 com o
 * {@code tracecontext} ligado, ele quebra.
 */
class OtelPropagatorsTest {

    static final int[] VERSAO_CORRIGIDA = {1, 67, 0};

    private static Properties carrega() throws Exception {
        Properties p = new Properties();
        try (InputStream in = OtelPropagatorsTest.class.getResourceAsStream("/application.properties")) {
            p.load(in);
        }
        return p;
    }

    /** Versão do SDK no classpath, a mesma que o SDK publica no recurso {@code telemetry.sdk.version}. */
    static String versaoDoSdk() throws Exception {
        return (String) Class.forName("io.opentelemetry.sdk.common.internal.OtelVersion").getField("VERSION").get(null);
    }

    /** Compara "1.67.0" (ou "1.67.0-alpha") com a versão mínima, campo a campo. */
    static boolean peloMenos(String versao, int[] minimo) {
        String[] partes = versao.split("-", 2)[0].split("\\.");
        for (int i = 0; i < minimo.length; i++) {
            int atual = i < partes.length ? Integer.parseInt(partes[i]) : 0;
            if (atual != minimo[i]) {
                return atual > minimo[i];
            }
        }
        return true;
    }

    @Test
    void propagadoresVoltaramAoPadrao() throws Exception {
        assertNull(carrega().getProperty("quarkus.otel.propagators"),
                "sem a linha, o Quarkus usa tracecontext,baggage; restringir de novo só com motivo registrado no LOG");
    }

    @Test
    void tracecontextLigadoSoComOpenTelemetryCorrigido() throws Exception {
        String versao = versaoDoSdk();
        assertTrue(peloMenos(versao, VERSAO_CORRIGIDA),
                "OpenTelemetry " + versao + " tem o ReDoS da CVE-2026-118259 no tracecontext; use quarkus.otel.propagators=baggage");
    }

    @Test
    void comparacaoDeVersoes() {
        assertTrue(peloMenos("1.67.0", VERSAO_CORRIGIDA));
        assertTrue(peloMenos("1.68.1", VERSAO_CORRIGIDA));
        assertTrue(peloMenos("2.0.0", VERSAO_CORRIGIDA));
        assertTrue(peloMenos("1.67.0-alpha", VERSAO_CORRIGIDA));
        assertTrue(!peloMenos("1.62.0", VERSAO_CORRIGIDA));
        assertTrue(!peloMenos("1.66.9", VERSAO_CORRIGIDA));
        assertTrue(!peloMenos("0.99.0", VERSAO_CORRIGIDA));
    }
}
