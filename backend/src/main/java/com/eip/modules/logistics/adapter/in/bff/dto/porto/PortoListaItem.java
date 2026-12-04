package com.eip.modules.logistics.adapter.in.bff.dto.porto;

import com.eip.modules.logistics.api.Indicador;
import com.eip.modules.logistics.domain.model.LogisticsContract.CongestionLevel;
import java.time.Instant;

/** One row of the ports list. */
public record PortoListaItem(
        String id,
        String name,
        String unLocode,
        String country,
        String city,
        String portType,
        String operator,
        Long annualCapacity,
        String operationalStatus,
        Indicador<Integer> logisticsScore,
        Indicador<CongestionLevel> congestionLevel,
        Instant lastUpdated) {
}
