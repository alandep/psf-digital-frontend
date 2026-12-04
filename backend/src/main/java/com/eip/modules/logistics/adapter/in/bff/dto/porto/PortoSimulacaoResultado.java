package com.eip.modules.logistics.adapter.in.bff.dto.porto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Simulation result (best = first alternative). {@code eta} = date + round-up of the best average time. */
public record PortoSimulacaoResultado(
        String bestPort,
        String bestRoute,
        BigDecimal estimatedCost,
        BigDecimal estimatedTime,
        LocalDate eta,
        BigDecimal delayRate,
        int sampleSize,
        List<PortoSimulacaoAlternativa> alternatives) {
}
