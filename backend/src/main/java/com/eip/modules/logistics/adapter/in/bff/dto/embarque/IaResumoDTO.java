package com.eip.modules.logistics.adapter.in.bff.dto.embarque;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * Resumo executivo por IA. Com IA indisponivel ou franquia esgotada, {@code summary}, {@code model} e
 * {@code generatedAt} ficam nulos e {@code aiNotice} traz a mensagem; score, alertas e indicadores
 * deterministicos seguem preenchidos.
 */
public record IaResumoDTO(
        String summary,
        List<String> suggestions,
        String model,
        OffsetDateTime generatedAt,
        Boolean cached,
        String aiNotice,
        Integer delayRiskScore,
        Integer delayDays,
        String trackingStatus,
        List<EmbarqueAlertaDTO> alertas,
        IaAutomacaoDTO iaAutomacao) {
}
