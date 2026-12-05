package com.eip.modules.logistics.domain.model;

/**
 * Status derivado do navio (nunca persistido), calculado pelo Motor_Indicadores a partir da
 * Viagem_Atual (Formula F1). Os tres valores cobrem todos os navios.
 */
public enum NavioStatus {
    EM_TRANSITO,
    NO_PORTO,
    SEM_VIAGEM
}
