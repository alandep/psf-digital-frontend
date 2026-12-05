package com.eip.modules.logistics.adapter.in.bff.dto.container;

import java.time.LocalDate;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Corpo de {@code POST /{id}/status}. {@code date} (aaaa-MM-dd) e exigida para GATE_IN (gate-in), CARREGADO
 * (embarque), CHEGOU (descarga), GATE_OUT (gate-out) e DEVOLVIDO (devolucao).
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ContainerStatusEntradaDTO(String status, LocalDate date, Long version) {
}
