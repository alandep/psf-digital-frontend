package com.eip.modules.logistics.adapter.in.bff.dto.transportadora;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Transport simulation input. {@code origin} and {@code destination} are port ids
 * (porto of the Tenant or porto_referencia), {@code product} is the commodity id, {@code modal}
 * is a modal of the contract vocabulary and {@code incoterm} an incoterm code.
 * {@code quantity} is in tonnes. {@code desiredDate} (aaaa-MM-dd) is the desired departure date
 * and cannot be in the past (422).
 */
public record TransportadoraSimulacaoRequest(
        @NotBlank String origin,
        @NotBlank String destination,
        @NotBlank String product,
        @NotNull @DecimalMin(value = "0", inclusive = false) BigDecimal quantity,
        @NotBlank String modal,
        String incoterm,
        @NotNull LocalDate desiredDate) {
}
