package com.sentinel.audit.resource;

import com.sentinel.audit.dto.HumanVerdictRequest;
import com.sentinel.audit.dto.HumanVerdictResponse;
import com.sentinel.audit.service.HumanVerdictService;
import com.sentinel.audit.service.HumanVerdictService.RuleVerdictSummary;
import jakarta.annotation.security.PermitAll;
import jakarta.inject.Inject;
import jakarta.validation.Valid;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

import java.util.List;

/** Vereditos humanos sobre achados conferidos por amostragem (tela Revisão humana). */
// Acesso: ApiKeyFilter (API_KEY) ou http.auth.permission do perfil oidc protegem /api/*; sem papéis adicionais por endpoint.
@PermitAll
@Path("/api/v1/reviews/verdicts")
@Produces(MediaType.APPLICATION_JSON)
@Tag(name = "Reviews", description = "Conferência humana de achados por amostragem")
public class HumanVerdictResource {

    @Inject
    HumanVerdictService service;

    @PUT
    @Consumes(MediaType.APPLICATION_JSON)
    @Operation(summary = "Registrar veredito humano",
            description = "Grava o veredito de uma pessoa sobre um achado (procede, não procede ou dúvida). Repetir regra, arquivo, linha e revisor atualiza o veredito anterior; não altera o achado nem suprime nada")
    public HumanVerdictResponse save(@Valid HumanVerdictRequest request) {
        return HumanVerdictResponse.from(service.save(request));
    }

    @DELETE
    @Operation(summary = "Apagar veredito humano",
            description = "Apaga o veredito que esta pessoa deu a este achado (regra, arquivo, linha e revisor). Só mexe na linha do próprio revisor e responde 204 também quando não havia veredito")
    @APIResponse(responseCode = "204", description = "Veredito apagado, ou não existia")
    @APIResponse(responseCode = "400", description = "Falta regra, arquivo, linha ou revisor",
            content = {@Content(mediaType = "application/json", schema = @Schema(ref = "ApiError"))})
    public Response delete(
            @Parameter(description = "Regra que gerou o achado.") @QueryParam("ruleId") String ruleId,
            @Parameter(description = "Arquivo do achado, como foi enviado ao gravar.") @QueryParam("filePath") String filePath,
            @Parameter(description = "Linha do achado (a partir de 1).") @QueryParam("lineNumber") int lineNumber,
            @Parameter(description = "Quem conferiu.") @QueryParam("reviewer") String reviewer) {
        service.remove(ruleId, filePath, lineNumber, reviewer);
        return Response.noContent().build();
    }

    @GET
    @Operation(summary = "Listar vereditos humanos",
            description = "Os vereditos dados, do mais recente para o mais antigo; com ruleId, só os daquela regra")
    public List<HumanVerdictResponse> list(
            @Parameter(description = "Regra para filtrar; ausente = todas.") @QueryParam("ruleId") String ruleId) {
        return service.list(ruleId).stream().map(HumanVerdictResponse::from).toList();
    }

    @GET
    @Path("/summary")
    @Operation(summary = "Resumo dos vereditos por regra",
            description = "Por regra: quantos achados conferidos procedem, quantos não procedem e a taxa de falso positivo conferido; a de maior taxa vem primeiro")
    public List<RuleVerdictSummary> summary() {
        return service.summary();
    }
}
