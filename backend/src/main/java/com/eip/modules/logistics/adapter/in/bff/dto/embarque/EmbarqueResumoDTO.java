package com.eip.modules.logistics.adapter.in.bff.dto.embarque;

import java.math.BigDecimal;
import java.util.Map;

/** Summary of the filtered shipment list. */
public record EmbarqueResumoDTO(
        int total,
        Map<String, Integer> porStatusEmbarque,
        Map<String, Integer> porStatusTracking,
        int embarquesAtivos,
        Map<String, BigDecimal> somaQuantidadePorUnidade) {
}
