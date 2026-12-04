package com.eip.modules.logistics.adapter.in.bff.dto.porto;

import com.eip.modules.logistics.api.Indicador;
import java.math.BigDecimal;

/** "Rotas Logísticas" tab: route derived from the Tenant's shipments through the port. No distance or emissions. */
public record PortoRotaLogistica(
        String id,
        String portId,
        String origin,
        String destination,
        int shipmentCount,
        Indicador<BigDecimal> avgTime,
        Indicador<BigDecimal> avgCost) {
}
