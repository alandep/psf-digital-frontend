package com.eip.modules.logistics.adapter.in.bff.dto.embarque;

import java.math.BigDecimal;

/**
 * Corpo do PUT /{id}/financeiro: campos de {@link EmbarqueInput.FinanceiroInput} mais
 * {@code version} (obrigatorio). Validado no servico para devolver 422 por campo.
 */
public record FinanceiroAtualizacaoInput(
        BigDecimal freightCost,
        BigDecimal insuranceCost,
        BigDecimal portCharges,
        String currency,
        Long version) {
}
