package com.sentinel.audit.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.quarkus.security.identity.SecurityIdentity;
import jakarta.enterprise.inject.Instance;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriInfo;
import java.lang.reflect.Proxy;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

/**
 * Os cinco ramos do {@link RoleAuthorizationFilter}: OIDC desligado, OPTIONS, rota pública, anônimo (401) e papel
 * insuficiente (403). Sem subir o Quarkus: o contexto, a identidade e o {@code Instance} são proxies dinâmicos que só
 * respondem o que o filtro pergunta.
 */
class RoleAuthorizationFilterTest {

    @Test
    void oidcDesligadoNaoAborta() {
        RoleAuthorizationFilter filter = filtro(false, null, false);
        Requisicao req = new Requisicao("DELETE", "/api/v1/settings");
        filter.filter(req.ctx());
        assertNull(req.abortada.get());
    }

    @Test
    void optionsNaoAborta() {
        RoleAuthorizationFilter filter = filtro(true, null, false);
        Requisicao req = new Requisicao("OPTIONS", "/api/v1/settings");
        filter.filter(req.ctx());
        assertNull(req.abortada.get());
    }

    @Test
    void rotaPublicaNaoAborta() {
        RoleAuthorizationFilter filter = filtro(true, null, false);
        Requisicao req = new Requisicao("GET", "/api/v1/health");
        filter.filter(req.ctx());
        assertNull(req.abortada.get());
    }

    @Test
    void anonimoGera401() {
        RoleAuthorizationFilter filter = filtro(true, identidade(true, Set.of()), true);
        Requisicao req = new Requisicao("GET", "/api/v1/audits");
        filter.filter(req.ctx());
        assertNotNull(req.abortada.get());
        assertEquals(401, req.abortada.get().getStatus());
    }

    @Test
    void semIdentidadeResolvivelGera401() {
        RoleAuthorizationFilter filter = filtro(true, null, false);
        Requisicao req = new Requisicao("GET", "/api/v1/audits");
        filter.filter(req.ctx());
        assertNotNull(req.abortada.get());
        assertEquals(401, req.abortada.get().getStatus());
    }

    @Test
    void papelDeLeituraEmRotaAdminGera403MencionandoAdmin() {
        RoleAuthorizationFilter filter = filtro(true, identidade(false, Set.of(RolePolicy.EXECUTOR)), true);
        Requisicao req = new Requisicao("PUT", "/api/v1/settings");
        filter.filter(req.ctx());
        Response resposta = req.abortada.get();
        assertNotNull(resposta);
        assertEquals(403, resposta.getStatus());
        assertTrue(String.valueOf(resposta.getEntity()).contains(RolePolicy.ADMIN),
                "a mensagem deve apontar o papel que falta: " + resposta.getEntity());
    }

    @Test
    void executorEmRotaDeExecutorPassa() {
        RoleAuthorizationFilter filter = filtro(true, identidade(false, Set.of(RolePolicy.EXECUTOR)), true);
        Requisicao req = new Requisicao("POST", "/api/v1/audits");
        filter.filter(req.ctx());
        assertNull(req.abortada.get());
    }

    // ---- apoio ----

    private static RoleAuthorizationFilter filtro(boolean oidc, SecurityIdentity identity, boolean resolvable) {
        RoleAuthorizationFilter filter = new RoleAuthorizationFilter();
        filter.oidcEnabled = oidc;
        filter.identities = instancia(identity, resolvable);
        return filter;
    }

    @SuppressWarnings("unchecked")
    private static Instance<SecurityIdentity> instancia(SecurityIdentity identity, boolean resolvable) {
        return (Instance<SecurityIdentity>) Proxy.newProxyInstance(
                RoleAuthorizationFilterTest.class.getClassLoader(), new Class<?>[] {Instance.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "isResolvable" -> resolvable;
                    case "get" -> identity;
                    default -> throw new UnsupportedOperationException(method.getName());
                });
    }

    private static SecurityIdentity identidade(boolean anonymous, Set<String> roles) {
        return (SecurityIdentity) Proxy.newProxyInstance(
                RoleAuthorizationFilterTest.class.getClassLoader(), new Class<?>[] {SecurityIdentity.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "isAnonymous" -> anonymous;
                    case "getRoles" -> roles;
                    default -> throw new UnsupportedOperationException(method.getName());
                });
    }

    /** Uma requisição falsa que guarda a resposta passada a {@code abortWith}. */
    private static final class Requisicao {
        final String method;
        final String path;
        final AtomicReference<Response> abortada = new AtomicReference<>();

        Requisicao(String method, String path) {
            this.method = method;
            this.path = path;
        }

        ContainerRequestContext ctx() {
            UriInfo uri = (UriInfo) Proxy.newProxyInstance(
                    RoleAuthorizationFilterTest.class.getClassLoader(), new Class<?>[] {UriInfo.class},
                    (proxy, m, args) -> {
                        if (m.getName().equals("getPath") && (args == null || args.length == 0)) {
                            return path;
                        }
                        throw new UnsupportedOperationException(m.getName());
                    });
            return (ContainerRequestContext) Proxy.newProxyInstance(
                    RoleAuthorizationFilterTest.class.getClassLoader(), new Class<?>[] {ContainerRequestContext.class},
                    (proxy, m, args) -> switch (m.getName()) {
                        case "getMethod" -> method;
                        case "getUriInfo" -> uri;
                        case "abortWith" -> {
                            abortada.set((Response) args[0]);
                            yield null;
                        }
                        default -> throw new UnsupportedOperationException(m.getName());
                    });
        }
    }
}
