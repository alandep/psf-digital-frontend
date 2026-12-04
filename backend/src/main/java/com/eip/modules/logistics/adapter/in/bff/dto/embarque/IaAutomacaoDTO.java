package com.eip.modules.logistics.adapter.in.bff.dto.embarque;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Deterministic indicators of the "IA & Automação" tab. When {@code semDados} is true the
 * predicted fields are null and {@code motivo} explains why (e.g. "Histórico insuficiente").
 */
public record IaAutomacaoDTO(
        String sugestaoRota,
        String portoSugeridoId,
        String portoSugerido,
        LocalDate etaPredito,
        Integer delayRiskScore,
        BigDecimal economiaEstimada,
        String melhorTransportadoraId,
        String melhorTransportadora,
        Integer tamanhoAmostra,
        boolean semDados,
        String motivo) {
}
