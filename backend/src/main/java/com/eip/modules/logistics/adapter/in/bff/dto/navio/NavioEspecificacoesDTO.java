package com.eip.modules.logistics.adapter.in.bff.dto.navio;

import java.math.BigDecimal;

import com.eip.modules.logistics.domain.model.UnidadeCapacidade;

/** Aba Especificações; campo nulo = Sem_Dados (motivo em {@code NavioDetalheDTO.semDados}). */
public record NavioEspecificacoesDTO(
        String owner,
        String operatorName,
        Integer yearBuilt,
        BigDecimal length,
        BigDecimal beam,
        BigDecimal draft,
        BigDecimal grossTonnage,
        BigDecimal deadweight,
        BigDecimal capacity,
        UnidadeCapacidade capacityUnit) {
}