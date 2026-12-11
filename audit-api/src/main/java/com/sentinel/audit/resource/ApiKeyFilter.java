package com.sentinel.audit.resource;

import jakarta.annotation.Priority;
import jakarta.ws.rs.Priorities;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerRequestFilter;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.ext.Provider;
import io.vertx.core.http.HttpServerRequest;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

/**
 * Protege a API com uma chave estática quando {@code sentinel.audit.api-key} (env {@code API_KEY}) está definida.
 * <p>
 * A chave é aceita no header {@code X-API-Key} ou como {@code Authorization: Bearer <chave>}.
 * O endpoint de health check é sempre público. Sem chave configurada, a API fica aberta
 * (adequado apenas para desenvolvimento local): o log de inicialização avisa quando isso ocorre.
 * <p>
 * Em produção prefira OIDC/SSO (quarkus-oidc); esta chave é uma proteção mínima, não um sistema de usuários.
 */
@Provider
@Priority(Priorities.AUTHENTICATION)
public class ApiKeyFilter implements ContainerRequestFilter {

    private static final String BEARER_PREFIX = "Bearer ";


    private static final String HEALTH_PATH = "api/v1/health";
    /** Webhooks se autenticam por assinatura HMAC / token próprio (segredo cadastrado no sistema), não pela API key. */
    private static final String WEBHOOK_PATH = "api/v1/webhooks/";
    /** O MCP se autentica pela chave de cada sistema (guardada como hash), não pela API key global. */
    private static final String MCP_PATH = "mcp/";

    private static final Logger LOG = Logger.getLogger(ApiKeyFilter.class);

    /** Máximo de linhas de auditoria por IP em cada janela (o 401 é devolvido sempre; só o log é limitado). */
    static final int LIMITE_LOG_POR_JANELA = 5;
    static final long JANELA_LOG_MS = 60_000L;
    private static final int MAX_IPS_RASTREADOS = 10_000;
    private static final int MAX_CAMINHO_LOG = 200;

    @ConfigProperty(name = "sentinel.audit.api-key")
    Optional<String> apiKey;

    @Context
    HttpServerRequest request;

    /** Relógio injetável para teste. */
    LongSupplier relogio = System::currentTimeMillis;

    /** Destino da linha de auditoria (o log; substituível em teste). */
    Consumer<String> saidaAuditoria = msg -> LOG.warn(msg);

    /** IP -> {início da janela, contagem}. */
    private final ConcurrentMap<String, long[]> janelas = new ConcurrentHashMap<>();

    @Override
    public void filter(ContainerRequestContext ctx) {
        if (apiKey.isEmpty() || apiKey.get().isBlank()) {
            return;
        }
        if ("OPTIONS".equalsIgnoreCase(ctx.getMethod())) {
            return; // preflight de CORS
        }
        if (isOpenPath(ctx.getUriInfo().getPath())) {
            return;
        }
        String provided = providedKey(ctx);
        if (provided == null || !constantTimeEquals(provided, apiKey.get())) {
            registrarNegado(ctx, provided == null ? "ausente" : "invalida");
            ctx.abortWith(Response.status(Response.Status.UNAUTHORIZED)
                    .header("WWW-Authenticate", "Bearer")
                    .entity("{\"error\":\"API key ausente ou inválida\"}")
                    .type("application/json")
                    .build());
        }
    }

    /** Auditoria de acesso: método, caminho, IP e motivo. Nunca o valor da chave; limitada por IP. */
    private void registrarNegado(ContainerRequestContext ctx, String motivo) {
        String ip = ipOrigem();
        if (!dentroDoLimite(ip)) {
            return;
        }
        saidaAuditoria.accept(String.format("acesso-negado metodo=%s caminho=%s ip=%s motivo=%s",
                limpar(ctx.getMethod()), limpar(ctx.getUriInfo().getPath()), limpar(ip), motivo));
    }

    private String ipOrigem() {
        try {
            if (request != null && request.remoteAddress() != null && request.remoteAddress().host() != null) {
                return request.remoteAddress().host();
            }
        } catch (RuntimeException e) {
            LOG.debugf("sem IP de origem (fora de uma requisição ativa): %s", e.getMessage());
        }
        return "desconhecido";
    }

    private boolean dentroDoLimite(String ip) {
        long agora = relogio.getAsLong();
        if (janelas.size() >= MAX_IPS_RASTREADOS) {
            janelas.entrySet().removeIf(e -> agora - e.getValue()[0] > JANELA_LOG_MS);
            if (janelas.size() >= MAX_IPS_RASTREADOS) {
                return false; // sob ataque distribuído: melhor calar que crescer sem limite
            }
        }
        boolean[] permitido = new boolean[1];
        janelas.compute(ip, (k, v) -> {
            if (v == null || agora - v[0] > JANELA_LOG_MS) {
                permitido[0] = true;
                return new long[] {agora, 1};
            }
            if (v[1] < LIMITE_LOG_POR_JANELA) {
                v[1]++;
                permitido[0] = true;
            }
            return v;
        });
        return permitido[0];
    }

    /** Evita injeção de linha de log: troca controles por espaço e trunca. */
    private static String limpar(String valor) {
        if (valor == null) {
            return "-";
        }
        String s = valor.replaceAll("[\\p{Cntrl}\\s]+", " ").trim();
        return s.length() > MAX_CAMINHO_LOG ? s.substring(0, MAX_CAMINHO_LOG) : s;
    }

    /** Saúde, webhooks e MCP não usam a API key global. */
    static boolean isOpenPath(String path) {
        if (path == null) {
            return false;
        }
        String normalized = path.replaceAll("^/+", "");
        return normalized.equals(HEALTH_PATH) || normalized.startsWith(HEALTH_PATH + "/") || normalized.startsWith(WEBHOOK_PATH) || normalized.startsWith(MCP_PATH);
    }

    /** A chave enviada: cabeçalho {@code X-API-Key} ou {@code Authorization: Bearer}; nulo se não veio. */
    private static String providedKey(ContainerRequestContext ctx) {
        String provided = ctx.getHeaderString("X-API-Key");
        if (provided != null) {
            return provided;
        }
        String auth = ctx.getHeaderString("Authorization");
        if (auth != null && auth.regionMatches(true, 0, BEARER_PREFIX, 0, BEARER_PREFIX.length())) {
            return auth.substring(BEARER_PREFIX.length()).trim();
        }
        return null;
    }

    private static boolean constantTimeEquals(String a, String b) {
        return MessageDigest.isEqual(a.getBytes(StandardCharsets.UTF_8), b.getBytes(StandardCharsets.UTF_8));
    }
}
