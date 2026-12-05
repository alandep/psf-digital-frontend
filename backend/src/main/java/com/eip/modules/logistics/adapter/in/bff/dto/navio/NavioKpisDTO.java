package com.eip.modules.logistics.adapter.in.bff.dto.navio;

/** KPIs da tela Navios; invariante: emTransito + noPorto + semViagem = totalRastreados. */
public record NavioKpisDTO(
        long totalRastreados,
        long emTransito,
        long noPorto,
        long semViagem,
        long comAlertaAtraso) {
}