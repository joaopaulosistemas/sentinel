package com.sentinel.audit.dto;

import com.sentinel.audit.model.HumanVerdict;
import com.sentinel.audit.model.VerdictKind;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

import java.time.LocalDateTime;

public record HumanVerdictResponse(
        @Schema(description = "Identificador do veredito.") Long id,
        @Schema(description = "Regra que gerou o achado.") String ruleId,
        @Schema(description = "Arquivo do achado.") String filePath,
        @Schema(description = "Linha do achado.") int lineNumber,
        @Schema(description = "Quem conferiu.") String reviewer,
        @Schema(description = "O que a pessoa concluiu.") VerdictKind verdict,
        @Schema(description = "Observação da pessoa; ausente se não houve.") String note,
        @Schema(description = "Quando o veredito foi dado ou atualizado.") LocalDateTime decidedAt) {

    public static HumanVerdictResponse from(HumanVerdict v) {
        return new HumanVerdictResponse(v.getId(), v.getRuleId(), v.getFilePath(), v.getLineNumber(), v.getReviewer(), v.getVerdict(), v.getNote(), v.getDecidedAt());
    }
}
