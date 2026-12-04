package com.eip.modules.logistics.adapter.in.bff.dto.porto;

import java.math.BigDecimal;
import java.time.Instant;

/** "Dados Gerais" tab. {@code name}, {@code unLocode} and {@code country} come from porto_referencia. */
public record PortoDadosGerais(
        String id,
        String portoReferenciaId,
        String name,
        String unLocode,
        String country,
        String city,
        BigDecimal latitude,
        BigDecimal longitude,
        String portType,
        String operator,
        Long annualCapacity,
        String operationalStatus,
        String operatingHours,
        Instant lastUpdated,
        long version) {
}

