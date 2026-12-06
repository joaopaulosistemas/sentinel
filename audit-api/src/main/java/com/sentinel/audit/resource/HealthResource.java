package com.sentinel.audit.resource;

import jakarta.annotation.security.PermitAll;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Endpoint de verificação de saúde da aplicação.
 */
// Acesso: público por desenho (health check).
@PermitAll
@Path("/api/v1/health")
@Produces(MediaType.APPLICATION_JSON)
@Tag(name = "Health", description = "Verificação de saúde da API")
public class HealthResource {

    private final DatabaseProbe banco;
    private final String version;

    @Inject
    public HealthResource(DatabaseProbe banco,
                          @ConfigProperty(name = "sentinel.version", defaultValue = "1.0.0") String version) {
        this.banco = banco;
        this.version = version;
    }

    /**
     * Retorna o status de saúde da aplicação, a versão e o timestamp atual.
     */
    @GET
    @Operation(summary = "Health check", description = "Retorna o status de saúde da API")
    public Map<String, Object> health() {
        return Map.of(
                "status", "UP",
                "version", version,
                "timestamp", LocalDateTime.now().toString()
        );
    }

    /**
     * Readiness: 200 só quando o banco responde; 503 caso contrário. O corpo traz apenas UP/DOWN por
     * verificação; a causa da falha não sai na resposta (evita vazar mensagem de exceção ou string de conexão).
     */
    @GET
    @Path("/ready")
    @Operation(summary = "Readiness", description = "200 quando as dependências (banco) respondem; 503 caso contrário")
    public Response ready() {
        boolean bancoUp;
        try {
            banco.ping();
            bancoUp = true;
        } catch (Exception e) {
            bancoUp = false;
        }
        Map<String, Object> corpo = new LinkedHashMap<>();
        corpo.put("status", bancoUp ? "UP" : "DOWN");
        corpo.put("checks", Map.of("database", bancoUp ? "UP" : "DOWN"));
        return Response.status(bancoUp ? Response.Status.OK : Response.Status.SERVICE_UNAVAILABLE).entity(corpo).build();
    }
}
