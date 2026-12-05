package com.eip.modules.logistics.adapter.in.bff.dto.container;

import java.math.BigDecimal;
import java.util.Map;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * Aba Demurrage (Formula F4), em USD sem conversao manual. {@code projectedCost} ausente = Sem_Dados.
 * {@code semDados} mapeia campo -> motivo (por exemplo "Sem fonte do armador ou terminal" para o valor cobrado por
 * terceiros).
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ContainerDemurrageDTO(
        int freeDays,
        int daysUsed,
        int freeDaysRemaining,
        int excessDays,
        BigDecimal demurrageDailyRate,
        BigDecimal demurrageCost,
        int detentionDays,
        BigDecimal detentionCost,
        BigDecimal accumulatedCost,
        BigDecimal projectedCost,
        String currency,
        Map<String, String> semDados) {
}
