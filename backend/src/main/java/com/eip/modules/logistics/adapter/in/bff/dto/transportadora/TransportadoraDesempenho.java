package com.eip.modules.logistics.adapter.in.bff.dto.transportadora;

import com.eip.modules.logistics.api.Indicador;
import java.math.BigDecimal;

/**
 * "Desempenho" tab, calculated from the Tenant's delivered shipments (docs/transportadoras-contract.md
 * section 5). Every indicator is Sem_Dados when there is no history for it.
 *
 * @param score carrier score 0..100
 * @param punctuality percent of delivered shipments with ATA on or before ETA (same calculation as {@code sla})
 * @param sla percent of delivered shipments with ATA on or before ETA
 * @param avgDeliveryTimeDays mean days from ETD to ATA of the delivered shipments that have both dates
 * @param costPerTon freight cost per tonne in BRL
 * @param totalDeliveries shipments with shipmentStatus ENTREGUE
 */
public record TransportadoraDesempenho(
        Indicador<Integer> score,
        Indicador<BigDecimal> punctuality,
        Indicador<BigDecimal> sla,
        Indicador<BigDecimal> avgDeliveryTimeDays,
        Indicador<BigDecimal> costPerTon,
        int totalDeliveries) {
}
