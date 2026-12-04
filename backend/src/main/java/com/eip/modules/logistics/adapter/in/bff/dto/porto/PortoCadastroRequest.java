package com.eip.modules.logistics.adapter.in.bff.dto.porto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.PositiveOrZero;
import java.math.BigDecimal;

/**
 * Port registration (POST) and edition (PUT). Name, UN/LOCODE and country are taken from
 * porto_referencia by the backend, never from the body. {@code version} is required on PUT (409 on mismatch).
 */
public record PortoCadastroRequest(
        @NotBlank String portoReferenciaId,
        String country,
        String city,
        @DecimalMin("-90") @DecimalMax("90") BigDecimal latitude,
        @DecimalMin("-180") @DecimalMax("180") BigDecimal longitude,
        @NotBlank String portType,
        String operator,
        @PositiveOrZero Long annualCapacity,
        @NotBlank String operationalStatus,
        String operatingHours,
        @Valid PortoInfraestrutura infraestrutura,
        Long version) {
}
