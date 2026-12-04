package com.eip.modules.logistics.adapter.in.bff.dto.porto;

import com.eip.modules.logistics.api.Indicador;
import com.eip.modules.logistics.domain.model.LogisticsContract.CongestionLevel;

/** Line of the ports ranking by logistics score (position starts at 1). */
public record PortoRankingItem(
        int position,
        String portId,
        String portName,
        Indicador<Integer> logisticsScore,
        Indicador<CongestionLevel> congestionLevel) {
}
