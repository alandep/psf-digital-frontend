package com.eip.modules.logistics.adapter.in.bff.dto.embarque;

import java.math.BigDecimal;
import java.time.LocalDate;

import com.eip.modules.logistics.api.Indicador;

/**
 * Financeiro do embarque com conversao para BRL (GET/PUT /{id}/financeiro). Mesmos campos de
 * {@link FinanceiroDTO} mais {@code totalCostBrl} (Sem_Dados quando a PTAX nao esta disponivel),
 * a taxa e a data da cotacao PTAX, a data solicitada e a {@code version} para a proxima edicao.
 */
public record FinanceiroConvertidoDTO(
        BigDecimal freightCost,
        BigDecimal insuranceCost,
        BigDecimal portCharges,
        BigDecimal totalCost,
        String currency,
        Indicador<BigDecimal> totalCostBrl,
        BigDecimal ptaxRate,
        LocalDate ptaxDate,
        LocalDate requestedDate,
        Long version) {
}
