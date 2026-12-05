package com.eip.modules.logistics.adapter.in.bff.dto.navio;

/** Resumo de IA do navio (somente texto sobre indicadores calculados). */
public record NavioIaDTO(String text, String model, String generatedAt, Boolean cached, String aiNotice) {
}