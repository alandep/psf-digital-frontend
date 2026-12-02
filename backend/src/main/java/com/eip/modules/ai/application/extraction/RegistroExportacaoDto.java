package com.eip.modules.ai.application.extraction;

import java.math.BigDecimal;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import jakarta.validation.Valid;
import jakarta.validation.constraints.PositiveOrZero;

/**
 * Registro de Exportação (RE legado) extraído de um documento digitalizado.
 * Todos os campos são opcionais: o que não consta no documento permanece
 * {@code null} (a extração nunca inventa valores). A conferência com os cadastros
 * atuais acontece depois, no módulo de customs.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record RegistroExportacaoDto(
        String reNumber,
        String originalDate,
        String exporterName,
        String exporterCnpj,
        String clientName,
        String destinationCountry,
        String incoterm,
        String portOrigin,
        String transportMode,
        String operationNature,
        String currency,
        @PositiveOrZero BigDecimal totalValue,
        @Valid List<Line> lines) {

    /** Linha (item) do RE. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Line(
            String productName,
            String ncm,
            @PositiveOrZero BigDecimal quantity,
            String unit,
            @PositiveOrZero BigDecimal value,
            @PositiveOrZero BigDecimal netWeightKg,
            @PositiveOrZero BigDecimal grossWeightKg,
            String lot) {}
}
