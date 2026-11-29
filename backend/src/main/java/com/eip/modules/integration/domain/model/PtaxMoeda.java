package com.eip.modules.integration.domain.model;

/** Moeda publicada na API PTAX do Banco Central. */
public record PtaxMoeda(String simbolo, String nomeFormatado, String tipoMoeda) {
}
