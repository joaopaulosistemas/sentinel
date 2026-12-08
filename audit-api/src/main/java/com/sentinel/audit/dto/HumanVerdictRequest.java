package com.sentinel.audit.dto;

import com.sentinel.audit.model.VerdictKind;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

/** Veredito de uma pessoa sobre um achado conferido. Repetir (regra, arquivo, linha, revisor) atualiza o veredito anterior. */
public record HumanVerdictRequest(
        @Schema(description = "Regra que gerou o achado.", example = "sentinel-sql-injection") @NotBlank @Size(max = 255) String ruleId,
        @Schema(description = "Arquivo do achado; na tela Revisão humana vai como repositório/caminho.", example = "acme/loja/src/main/java/app/UserDao.java") @NotBlank @Size(max = 1000) String filePath,
        @Schema(description = "Linha do achado (a partir de 1).", example = "42") @Min(1) int lineNumber,
        @Schema(description = "Quem conferiu.", example = "maria") @NotBlank @Size(max = 255) String reviewer,
        @Schema(description = "O que a pessoa concluiu: procede, não procede ou dúvida.") @NotNull VerdictKind verdict,
        @Schema(description = "Observação opcional, de até 1000 caracteres.", example = "O valor vem de uma constante de teste.") @Size(max = 1000) String note) {}
