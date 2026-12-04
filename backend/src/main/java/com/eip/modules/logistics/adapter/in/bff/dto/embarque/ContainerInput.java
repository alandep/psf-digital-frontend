package com.eip.modules.logistics.adapter.in.bff.dto.embarque;

import java.math.BigDecimal;
import java.time.LocalDate;

import com.eip.modules.logistics.domain.model.ContainerType;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/** Container input of a shipment create/update request. */
public record ContainerInput(
        String id,
        @NotBlank @Size(max = 11) String containerNumber,
        @NotNull ContainerType containerType,
        @Size(max = 50) String sealNumber,
        @PositiveOrZero BigDecimal tareWeight,
        @PositiveOrZero BigDecimal grossWeight,
        @PositiveOrZero BigDecimal netWeight,
        LocalDate stuffingDate) {
}
