package com.eip.modules.logistics.adapter.in.bff.dto.embarque;

import java.math.BigDecimal;

/** Shipment costs. */
public record FinanceiroDTO(
        BigDecimal freightCost,
        BigDecimal insuranceCost,
        BigDecimal portCharges,
        BigDecimal totalCost,
        String currency) {
}
