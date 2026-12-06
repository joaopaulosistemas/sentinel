package com.sentinel.audit.resource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.vertx.core.http.HttpServerRequest;
import io.vertx.core.net.SocketAddress;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.core.UriInfo;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ApiKeyFilterAuditoriaTest {

    private static final String CHAVE = "chave-super-secreta-123";

    private final List<String> linhas = new ArrayList<>();
    private final AtomicLong agora = new AtomicLong(1_000_000L);
    private ApiKeyFilter filtro;

    @BeforeEach
    void preparar() {
        filtro = new ApiKeyFilter();
        filtro.apiKey = Optional.of(CHAVE);
        filtro.relogio = agora::get;
        filtro.saidaAuditoria = linhas::add;
        filtro.request = requisicaoDe("203.0.113.7");
    }

    private static HttpServerRequest requisicaoDe(String ip) {
        HttpServerRequest req = mock(HttpServerRequest.class);
        SocketAddress addr = mock(SocketAddress.class);
        when(addr.host()).thenReturn(ip);
        when(req.remoteAddress()).thenReturn(addr);
        return req;
    }

    private ContainerRequestContext ctx(String metodo, String caminho, String xApiKey, String authorization) {
        ContainerRequestContext ctx = mock(ContainerRequestContext.class);
        UriInfo uri = mock(UriInfo.class);
        when(uri.getPath()).thenReturn(caminho);
        when(ctx.getUriInfo()).thenReturn(uri);
        when(ctx.getMethod()).thenReturn(metodo);
        when(ctx.getHeaderString("X-API-Key")).thenReturn(xApiKey);
        when(ctx.getHeaderString("Authorization")).thenReturn(authorization);
        return ctx;
    }

    private List<String> auditoria() {
        return linhas.stream().filter(l -> l.contains("acesso-negado")).toList();
    }

    @Test
    void registraLinhaEstruturadaNo401SemOValorDaChave() {
        filtro.filter(ctx("GET", "/api/v1/audits", "chave-errada-xyz", null));

        assertEquals(1, auditoria().size());
        String linha = auditoria().get(0);
        assertTrue(linha.contains("metodo=GET"), linha);
        assertTrue(linha.contains("caminho=/api/v1/audits"), linha);
        assertTrue(linha.contains("ip=203.0.113.7"), linha);
        assertTrue(linha.contains("motivo=invalida"), linha);
        assertFalse(linha.contains("chave-errada-xyz"), linha);
        assertFalse(linha.contains(CHAVE), linha);
    }

    @Test
    void motivoAusenteQuandoNaoVemChave() {
        filtro.filter(ctx("POST", "/api/v1/audits", null, null));
        assertTrue(auditoria().get(0).contains("motivo=ausente"), auditoria().get(0));
    }

    @Test
    void bearerInvalidoNaoVazaOToken() {
        filtro.filter(ctx("GET", "/api/v1/audits", null, "Bearer token-vazavel-999"));
        assertEquals(1, auditoria().size());
        assertFalse(linhas.stream().anyMatch(l -> l.contains("token-vazavel-999")));
    }

    @Test
    void chaveValidaERotasAbertasNaoRegistramNada() {
        filtro.filter(ctx("GET", "/api/v1/audits", CHAVE, null));
        filtro.filter(ctx("GET", "/api/v1/health", null, null));
        filtro.filter(ctx("POST", "/api/v1/webhooks/github", null, null));
        filtro.filter(ctx("POST", "/mcp/sistema", null, null));
        filtro.filter(ctx("OPTIONS", "/api/v1/audits", null, null));
        assertTrue(auditoria().isEmpty(), auditoria().toString());
    }

    @Test
    void semChaveConfiguradaNaoRegistraNada() {
        filtro.apiKey = Optional.empty();
        filtro.filter(ctx("GET", "/api/v1/audits", null, null));
        assertTrue(auditoria().isEmpty());
    }

    @Test
    void limitaATaxaPorIpEVoltaAposAJanela() {
        for (int i = 0; i < 20; i++) {
            filtro.filter(ctx("GET", "/api/v1/audits", null, null));
        }
        assertEquals(ApiKeyFilter.LIMITE_LOG_POR_JANELA, auditoria().size());

        filtro.request = requisicaoDe("198.51.100.9");
        filtro.filter(ctx("GET", "/api/v1/audits", null, null));
        assertEquals(ApiKeyFilter.LIMITE_LOG_POR_JANELA + 1, auditoria().size(), "outro IP tem a sua cota");

        agora.addAndGet(ApiKeyFilter.JANELA_LOG_MS + 1);
        filtro.request = requisicaoDe("203.0.113.7");
        filtro.filter(ctx("GET", "/api/v1/audits", null, null));
        assertEquals(ApiKeyFilter.LIMITE_LOG_POR_JANELA + 2, auditoria().size(), "nova janela volta a registrar");
    }

    @Test
    void respostaContinuaSendo401MesmoSemLog() {
        ContainerRequestContext c = ctx("GET", "/api/v1/audits", null, null);
        for (int i = 0; i < 20; i++) {
            filtro.filter(c);
        }
        verify(c, org.mockito.Mockito.times(20)).abortWith(any());
    }

    @Test
    void neutralizaQuebraDeLinhaNoCaminho() {
        filtro.filter(ctx("GET", "/api/v1/x\nacesso-negado falso ip=1.1.1.1", null, null));
        assertEquals(1, auditoria().size());
        assertFalse(auditoria().get(0).contains("\n"));
    }

    @Test
    void semIpDisponivelUsaDesconhecido() {
        filtro.request = null;
        filtro.filter(ctx("GET", "/api/v1/audits", null, null));
        assertTrue(auditoria().get(0).contains("ip=desconhecido"), auditoria().get(0));
    }

    @Test
    void chaveValidaNaoAborta() {
        ContainerRequestContext c = ctx("GET", "/api/v1/audits", CHAVE, null);
        filtro.filter(c);
        verify(c, never()).abortWith(any());
    }
}
