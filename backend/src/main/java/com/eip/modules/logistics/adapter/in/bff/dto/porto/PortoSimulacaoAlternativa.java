package com.eip.modules.logistics.adapter.in.bff.dto.porto;

import java.math.BigDecimal;

/** Port/route alternative already ordered by the Motor_Indicadores. cost in BRL, time in days, delayRate in 0..1. */
public record PortoSimulacaoAlternativa(
        int position,
        String portId,
        String port,
        String routeId,
        String route,
        BigDecimal cost,
        BigDecimal time,
        BigDecimal delayRate,
        int sampleSize) {
}
