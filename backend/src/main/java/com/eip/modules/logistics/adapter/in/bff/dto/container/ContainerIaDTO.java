package com.eip.modules.logistics.adapter.in.bff.dto.container;

import java.time.Instant;

import com.fasterxml.jackson.annotation.JsonInclude;

/** Resumo de IA do container ("Gerado por IA"). Falha da IA vira {@code aiNotice}; os indicadores seguem intactos. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ContainerIaDTO(String text, String model, Instant generatedAt, Boolean cached, String aiNotice) {
}
