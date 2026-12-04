package com.eip.modules.logistics.adapter.in.bff.dto.embarque;

import java.math.BigDecimal;
import java.time.LocalDate;

import com.eip.modules.logistics.domain.model.ContainerType;

/** Container of a shipment. Field names match the TypeScript {@code Container}. */
public record ContainerDTO(
        String id,
        String containerNumber,
        ContainerType containerType,
        String sealNumber,
        BigDecimal tareWeight,
        BigDecimal grossWeight,
        BigDecimal netWeight,
        LocalDate stuffingDate) {
}
