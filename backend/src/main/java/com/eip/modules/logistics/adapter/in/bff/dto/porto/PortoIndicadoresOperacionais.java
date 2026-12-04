package com.eip.modules.logistics.adapter.in.bff.dto.porto;

import com.eip.modules.logistics.api.Indicador;
import com.eip.modules.logistics.domain.model.LogisticsContract.CongestionLevel;
import java.math.BigDecimal;
import java.time.Instant;

/**
 * "Indicadores Operacionais" tab. Times are in days; {@code currentOccupancy} is a ratio
 * (1.0 = 100%). Every indicator without history is Sem_Dados.
 */
public record PortoIndicadoresOperacionais(
        String portId,
        Indicador<BigDecimal> avgWaitTime,
        Indicador<BigDecimal> avgBerthingTime,
        Indicador<BigDecimal> avgClearanceTime,
        Indicador<Double> currentOccupancy,
        Indicador<CongestionLevel> congestionLevel,
        Indicador<BigDecimal> dailyMovement,
        int sampleSize,
        Instant lastUpdated) {
}
