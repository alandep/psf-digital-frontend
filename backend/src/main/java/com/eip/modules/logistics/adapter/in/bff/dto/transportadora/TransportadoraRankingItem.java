package com.eip.modules.logistics.adapter.in.bff.dto.transportadora;

import com.eip.modules.logistics.api.Indicador;
import java.math.BigDecimal;

/**
 * Ranking line of the simulation, from {@code MotorIndicadoresService.montarRankingTransportadoras}.
 *
 * @param position starts at 1
 * @param sla percent on time of the carrier on the route and modal
 * @param costPerTon BRL per tonne, Sem_Dados when unknown
 * @param availability true/false when a source exists, null (unknown) otherwise
 * @param sampleSize delivered shipments of the carrier on the route and modal
 */
public record TransportadoraRankingItem(
        int position,
        String carrierId,
        String carrierName,
        BigDecimal sla,
        Indicador<BigDecimal> costPerTon,
        Boolean availability,
        int sampleSize) {
}
