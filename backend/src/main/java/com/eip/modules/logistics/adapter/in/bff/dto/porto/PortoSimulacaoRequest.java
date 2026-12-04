package com.eip.modules.logistics.adapter.in.bff.dto.porto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Export simulation input. {@code product}, {@code origin}, {@code destination} and
 * {@code incoterm} are ids/codes picked from the reference combos; {@code date} is not in the past (422).
 */
public record PortoSimulacaoRequest(
        @NotBlank String product,
        @NotNull @Positive BigDecimal quantity,
        @NotBlank String origin,
        @NotBlank String destination,
        @NotBlank String incoterm,
        @NotNull LocalDate date) {
}
