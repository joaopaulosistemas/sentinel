package com.sentinel.audit.resource;

import com.sentinel.audit.dto.HumanVerdictRequest;
import com.sentinel.audit.dto.HumanVerdictResponse;
import com.sentinel.audit.service.HumanVerdictService;
import com.sentinel.audit.service.HumanVerdictService.RuleVerdictSummary;
import jakarta.annotation.security.PermitAll;
import jakarta.inject.Inject;
import jakarta.validation.Valid;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter;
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
