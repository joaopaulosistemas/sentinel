package com.sentinel.audit.resource;

import com.sentinel.audit.dto.AuditDiffResponse;
import com.sentinel.audit.dto.FindingMapper;
import com.sentinel.audit.dto.FindingResponse;
import com.sentinel.audit.dto.FixPlanDto;
import com.sentinel.audit.dto.IsoQualityDto;
import com.sentinel.audit.dto.ScoreExplanationDto;
import com.sentinel.audit.insights.AuditInsights;
import com.sentinel.audit.model.Severity;
import com.sentinel.audit.service.FindingLifecycleService;
import com.sentinel.audit.service.InvalidInputException;
import com.sentinel.audit.service.NewCodeGate;
import jakarta.annotation.security.PermitAll;
import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;

import java.util.List;
import java.util.Locale;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

/**
 * Leituras analíticas de uma auditoria: comparação com a anterior, quality gate de código novo, insights, explicação da
 * nota e plano de correção.
 */
// Acesso: ApiKeyFilter (API_KEY) ou http.auth.permission do perfil oidc protegem /api/*; sem papéis adicionais por endpoint.
@PermitAll
@Path("/api/v1/audits")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
@Tag(name = "Audits", description = "Análises de auditorias")
public class AuditAnalysisResource {

    @Inject
    AuditReports reports;

    @Inject
    AuditStatusViews statusViews;

    @Inject
    FindingLifecycleService lifecycle;

    /**
     * Veredito do quality gate de código novo.
     *
     * @param auditId     auditoria avaliada
     * @param result      APROVADO, REPROVADO ou SEM_BASE (primeira auditoria da branch: não reprova)
     * @param passed      {@code false} só quando reprovado
     * @param hasBaseline havia auditoria anterior (mesmo sistema e branch) para comparar
     * @param threshold   severidade mínima que reprova (a pedida, ou HIGH)
     * @param newCount    achados ativos novos desde a base
     * @param legacyCount achados ativos que já existiam na base (nunca reprovam)
     * @param blocking    achados novos com severidade igual ou acima do limite: os que reprovam
     */
    public record NewCodeGateResponse(
            @Schema(description = "Auditoria avaliada.") Long auditId,
            @Schema(description = "APROVADO, REPROVADO ou SEM_BASE (primeira auditoria da branch: não há com o que comparar e não reprova).") NewCodeGate.Result result,
            @Schema(description = "Falso só quando o gate reprovou.") boolean passed,
            @Schema(description = "Havia auditoria anterior do mesmo sistema e branch para comparar.") boolean hasBaseline,
            @Schema(description = "Severidade mínima que reprova: a pedida em ?threshold, ou HIGH.") Severity threshold,
            @Schema(description = "Quantos achados ativos são novos desde a auditoria base.") int newCount,
            @Schema(description = "Quantos achados ativos já existiam na auditoria base (nunca reprovam).") int legacyCount,
            @Schema(description = "Achados novos com severidade igual ou acima do limite: os que reprovam.") List<FindingResponse> blocking) {

        static NewCodeGateResponse of(Long auditId, NewCodeGate.Verdict v) {
            return new NewCodeGateResponse(auditId, v.result(), v.passed(), v.result() != NewCodeGate.Result.SEM_BASE,
                    v.threshold(), v.newCount(), v.legacyCount(), v.blocking().stream().map(FindingMapper::toResponse).toList());
        }
    }


    /**
     * Compara a auditoria com a anterior do mesmo sistema/branch: o que é novo, o que foi corrigido.
     */
    @GET
    @Path("/{id}/diff")
    @Operation(summary = "Comparar com a auditoria anterior",
            description = "Findings novos e corrigidos desde a auditoria anterior (mesmo sistema e branch)")
    public AuditDiffResponse getDiff(@PathParam("id") Long id) {
        return reports.diff(id);
    }

    /**
     * Quality gate por código novo: reprova só pelos achados ativos que apareceram desde a auditoria anterior (a mesma
     * da comparação) com severidade igual ou acima de {@code threshold}; os legados nunca reprovam. É o veredito que o
     * {@code audit-cli --fail-on-new} usa, para a tela, o CI e o relatório dizerem a mesma coisa.
     */
    @GET
    @Path("/{id}/new-code-gate")
    @Operation(summary = "Quality gate de código novo",
            description = "Aprova ou reprova a auditoria só pelos findings novos desde a anterior (mesmo sistema e branch); "
                    + "?threshold=CRITICAL|HIGH|MEDIUM|LOW|INFO, padrão HIGH. Sem auditoria anterior o resultado é SEM_BASE e não reprova.")
    public NewCodeGateResponse getNewCodeGate(@PathParam("id") Long id, @QueryParam("threshold") String threshold) {
        return NewCodeGateResponse.of(id, lifecycle.newCodeGate(id, parseThreshold(threshold)));
    }

    /** Severidade do parâmetro, sem diferenciar maiúsculas; ausente ou em branco devolve {@code null} (o serviço usa HIGH). */
    static Severity parseThreshold(String threshold) {
        if (threshold == null || threshold.isBlank()) {
            return null;
        }
        try {
            return Severity.valueOf(threshold.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new InvalidInputException("Severidade inválida em threshold: '" + threshold.trim()
                    + "'. Use CRITICAL, HIGH, MEDIUM, LOW, INFO.", e);
        }
    }

    /**
     * Auditoria completa: resumo executivo, relatório por área, tabela de dívida técnica (P0–P3), quick wins,
     * plano em fases e o que não foi possível verificar.
     */
    @GET
    @Path("/{id}/insights")
    @Produces(MediaType.APPLICATION_JSON)
    @Operation(summary = "Visão de auditoria completa",
            description = "Áreas, dívida técnica priorizada, quick wins, roadmap em fases e limites da verificação")
    public AuditInsights getInsights(@PathParam("id") Long id) {
        return statusViews.insights(id);
    }

    /**
     * De onde vem a nota, por dimensão e regra, com o teto por regra marcado. Com {@code without} (ids de regra
     * separados por vírgula) mostra como a nota ficaria sem elas: a simulação "e se".
     */
    @GET
    @Path("/{id}/score-explanation")
    @Operation(summary = "Explicação da nota", description = "Quanto cada regra tirou em cada dimensão; com ?without=regra1,regra2 simula a nota sem elas")
    public ScoreExplanationDto getScoreExplanation(@PathParam("id") Long id, @QueryParam("without") String without) {
        return reports.scoreExplanation(id, without);
    }

    /**
     * Qualidade por característica da ISO/IEC 25010 (segurança, manutenibilidade, confiabilidade, desempenho), com as
     * características que o Sentinel não avalia marcadas como tal. {@code perfil}: padrao, financeiro ou interno.
     * {@code metas}: notas mínimas, por exemplo {@code security:90,maintainability:75}.
     */
    @GET
    @Path("/{id}/iso25010")
    @Operation(summary = "Qualidade ISO/IEC 25010", description = "Nota por característica, ponderada por perfil, com metas opcionais (?metas=security:90). Alinhamento de vocabulário, não certificação.")
    public IsoQualityDto getIsoQuality(@PathParam("id") Long id, @QueryParam("perfil") String perfil, @QueryParam("metas") String metas) {
        return reports.isoQuality(id, perfil, metas);
    }

    /**
     * O que corrigir primeiro: problemas por regra, com quanto a nota sobe ao resolver cada um.
     */
    @GET
    @Path("/{id}/fix-plan")
    @Operation(summary = "Plano de correção", description = "Problemas ordenados pelo ganho de nota, com a orientação de correção")
    public FixPlanDto getFixPlan(@PathParam("id") Long id) {
        return reports.fixPlan(id);
    }
}
