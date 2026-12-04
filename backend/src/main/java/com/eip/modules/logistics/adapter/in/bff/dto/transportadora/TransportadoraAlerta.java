package com.eip.modules.logistics.adapter.in.bff.dto.transportadora;

/**
 * Deterministic alert of the Motor_Indicadores (never produced by AI).
 *
 * @param severity LOW, MEDIUM, HIGH or CRITICAL
 * @param code stable code of the rule (e.g. SLA_BAIXO, CUSTO_ACIMA_REFERENCIA, SEM_ENTREGAS, STATUS_SUSPENSA)
 * @param message pt-BR text with the numbers that triggered the rule
 */
public record TransportadoraAlerta(
        String severity,
        String code,
        String message) {
}
