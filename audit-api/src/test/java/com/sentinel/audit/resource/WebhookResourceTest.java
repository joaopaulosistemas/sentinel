package com.sentinel.audit.resource;

import com.sentinel.audit.model.AuditedSystem;
import com.sentinel.audit.service.WebhookService;
import jakarta.ws.rs.core.Response;
import org.junit.jupiter.api.Test;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Rotas públicas de webhook (sem API key): o que decide 400, 401, 200 (ping ou evento ignorado) e 202.
 * O {@link WebhookService} é trocado por um falso; a conferência da assinatura é a real.
 */
class WebhookResourceTest {

    private static final String SEGREDO = "segredo-do-sistema";
    private static final byte[] PUSH = ("{\"ref\":\"refs/heads/main\",\"after\":\"abc123\","
            + "\"repository\":{\"clone_url\":\"https://github.com/org/repo.git\"}}").getBytes(StandardCharsets.UTF_8);

    static class Fake extends WebhookService {
        List<AuditedSystem> sistemas = List.of(sistema(42L));
        int disparos;
        String origem;
        Set<Long> idsPermitidos;
        WebhookService.Push push;

        @Override
        public List<AuditedSystem> withSecret(List<String> repoUrls) {
            return sistemas;
        }

        @Override
        public String secretOf(AuditedSystem system) {
            return SEGREDO;
        }

        @Override
        public int trigger(WebhookService.Push push, String source, Set<Long> allowedIds) {
            disparos++;
            this.push = push;
            this.origem = source;
            this.idsPermitidos = allowedIds;
            return 1;
        }
    }

    private static AuditedSystem sistema(long id) {
        AuditedSystem s = new AuditedSystem();
        s.setId(id);
        s.setWebhookSecretEnc("cifrado");
        return s;
    }

    private static WebhookResource recurso(Fake fake) {
        WebhookResource r = new WebhookResource();
        r.webhookService = fake;
        return r;
    }

    private static String assinatura(String segredo, byte[] corpo) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(segredo.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return "sha256=" + HexFormat.of().formatHex(mac.doFinal(corpo));
    }

    private static Map<?, ?> corpo(Response r) {
        return (Map<?, ?>) r.getEntity();
    }

    @Test
    void jsonInvalido_respondeBadRequestSemDisparar() throws Exception {
        Fake fake = new Fake();
        byte[] lixo = "{isto não é json".getBytes(StandardCharsets.UTF_8);

        Response r = recurso(fake).github(assinatura(SEGREDO, lixo), "push", lixo);

        assertEquals(400, r.getStatus());
        assertEquals("JSON inválido", corpo(r).get("error"));
        assertEquals(0, fake.disparos);
    }

    @Test
    void assinaturaErrada_respondeUnauthorizedSemDispararAuditoria() throws Exception {
        Fake fake = new Fake();

        Response r = recurso(fake).github(assinatura("outro-segredo", PUSH), "push", PUSH);

        assertEquals(401, r.getStatus());
        assertEquals(0, fake.disparos, "assinatura errada não pode disparar auditoria");
    }

    @Test
    void semAssinatura_respondeUnauthorizedSemDisparar() {
        Fake fake = new Fake();

        Response r = recurso(fake).github(null, "push", PUSH);

        assertEquals(401, r.getStatus());
        assertEquals(0, fake.disparos);
    }

    @Test
    void repositorioSemSistemaComSegredo_respondeUnauthorized() throws Exception {
        Fake fake = new Fake();
        fake.sistemas = List.of();

        Response r = recurso(fake).github(assinatura(SEGREDO, PUSH), "push", PUSH);

        assertEquals(401, r.getStatus());
        assertEquals(0, fake.disparos);
    }

    @Test
    void ping_respondePong() throws Exception {
        Fake fake = new Fake();
        byte[] ping = "{\"zen\":\"x\",\"repository\":{\"clone_url\":\"https://github.com/org/repo.git\"}}"
                .getBytes(StandardCharsets.UTF_8);

        Response r = recurso(fake).github(assinatura(SEGREDO, ping), "ping", ping);

        assertEquals(200, r.getStatus());
        assertEquals("pong", corpo(r).get("message"));
        assertEquals(0, fake.disparos);
    }

    @Test
    void eventoQueNaoEPush_respondeOkComZeroDisparos() throws Exception {
        Fake fake = new Fake();

        Response r = recurso(fake).github(assinatura(SEGREDO, PUSH), "issues", PUSH);

        assertEquals(200, r.getStatus());
        assertEquals(0, corpo(r).get("triggered"));
        assertEquals("evento issues", corpo(r).get("ignored"));
        assertEquals(0, fake.disparos);
    }

    @Test
    void pushEmTag_respondeOkComZeroDisparos() throws Exception {
        Fake fake = new Fake();
        byte[] tag = ("{\"ref\":\"refs/tags/v1\",\"after\":\"abc123\","
                + "\"repository\":{\"clone_url\":\"https://github.com/org/repo.git\"}}").getBytes(StandardCharsets.UTF_8);

        Response r = recurso(fake).github(assinatura(SEGREDO, tag), "push", tag);

        assertEquals(200, r.getStatus());
        assertEquals(0, corpo(r).get("triggered"));
        assertEquals(0, fake.disparos);
    }

    @Test
    void pushValido_respondeAcceptedEDisparaSoOsSistemasAutenticados() throws Exception {
        Fake fake = new Fake();

        Response r = recurso(fake).github(assinatura(SEGREDO, PUSH), "push", PUSH);

        assertEquals(202, r.getStatus());
        assertEquals(1, corpo(r).get("triggered"));
        assertEquals(1, fake.disparos);
        assertEquals("webhook-github", fake.origem);
        assertEquals(Set.of(42L), fake.idsPermitidos);
        assertEquals("main", fake.push.branch());
    }

    @Test
    void gitlabComTokenErrado_respondeUnauthorizedSemDisparar() {
        Fake fake = new Fake();

        Response r = recurso(fake).gitlab("token-errado", PUSH);

        assertEquals(401, r.getStatus());
        assertEquals(0, fake.disparos);
    }

    @Test
    void gitlabComTokenCerto_respondeAccepted() {
        Fake fake = new Fake();

        Response r = recurso(fake).gitlab(SEGREDO, PUSH);

        assertEquals(202, r.getStatus());
        assertEquals("webhook-gitlab", fake.origem);
        assertEquals(1, fake.disparos);
    }
}
