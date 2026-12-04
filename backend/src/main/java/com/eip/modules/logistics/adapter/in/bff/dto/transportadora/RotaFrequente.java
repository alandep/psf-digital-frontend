package com.eip.modules.logistics.adapter.in.bff.dto.transportadora;

import com.eip.modules.logistics.api.Indicador;
import java.math.BigDecimal;

/**
 * Route derived from the Tenant's shipments of the carrier (never typed by hand).
 *
 * @param origin port of origin name
 * @param destination port of destination name
 * @param shipmentCount shipments of the carrier on this origin/destination
 * @param avgTimeDays mean days from ETD to ATA of the delivered ones, Sem_Dados without them
 * @param avgFreightCost mean freight cost in BRL of the delivered ones, Sem_Dados without them
 */
public record RotaFrequente(
        String origin,
        String destination,
        int shipmentCount,
        Indicador<BigDecimal> avgTimeDays,
        Indicador<BigDecimal> avgFreightCost) {
}
