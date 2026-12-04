package com.eip.modules.logistics.adapter.in.bff.dto.porto;

import com.eip.modules.logistics.api.Indicador;

/**
 * Simulation response. {@code resultado} is Sem_Dados ("Histórico insuficiente para simular esta rota")
 * when there is no sufficient history. {@code explanation} (AI text over the computed alternatives) is
 * null when Sem_Dados or when the AI is unavailable ({@code aiNotice}).
 */
public record PortoSimulacaoResposta(
        Indicador<PortoSimulacaoResultado> resultado,
        String explanation,
        String aiNotice) {
}
