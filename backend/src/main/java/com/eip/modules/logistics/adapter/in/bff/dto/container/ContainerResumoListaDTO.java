package com.eip.modules.logistics.adapter.in.bff.dto.container;

/** Resposta de {@code GET /bff/logistica/containers/resumo}: KPIs e chips do mesmo conjunto filtrado. */
public record ContainerResumoListaDTO(ContainerKpisDTO kpis, ContainerChipsDTO chips) {
}
