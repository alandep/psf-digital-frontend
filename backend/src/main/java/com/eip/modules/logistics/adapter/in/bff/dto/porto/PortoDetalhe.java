package com.eip.modules.logistics.adapter.in.bff.dto.porto;

/** Port detail: "Dados Gerais" and "Infraestrutura" tabs (the other tabs have their own endpoints). */
public record PortoDetalhe(PortoDadosGerais dadosGerais, PortoInfraestrutura infraestrutura) {
}
