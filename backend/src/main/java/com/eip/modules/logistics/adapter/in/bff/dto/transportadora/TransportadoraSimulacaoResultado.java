package com.eip.modules.logistics.adapter.in.bff.dto.transportadora;

import com.eip.modules.logistics.api.Indicador;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Transport simulation output. With no qualified carrier, {@code semDados} is true, {@code motivo}
 * is "Histórico insuficiente para simular este transporte" and the other fields are null/empty.
 *
 * @param bestCarrierId first of the ranking
 * @param bestCarrier name of the first of the ranking
 * @param estimatedCost costPerTon of the best carrier x quantity, in BRL
 * @param estimatedTime mean days ETD to ATA of the best carrier's delivered shipments on the route
 * @param eta desiredDate + estimatedTime days, null when estimatedTime is Sem_Dados
 * @param availability availability of the best carrier (see {@link TransportadoraRankingItem})
 * @param sampleSize delivered shipments of the best carrier on the route and modal
 * @param aiExplanation AI text that explains the ranking, null without AI
 * @param aiUnavailableReason why there is no AI text (quota exhausted or AI unavailable)
 */
public record TransportadoraSimulacaoResultado(
        boolean semDados,
        String motivo,
        String bestCarrierId,
        String bestCarrier,
        Indicador<BigDecimal> estimatedCost,
        Indicador<BigDecimal> estimatedTime,
        LocalDate eta,
        Boolean availability,
        int sampleSize,
        List<TransportadoraRankingItem> ranking,
        String aiExplanation,
        String aiUnavailableReason) {
}
