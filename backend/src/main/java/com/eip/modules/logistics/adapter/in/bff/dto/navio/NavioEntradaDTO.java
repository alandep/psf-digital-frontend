package com.eip.modules.logistics.adapter.in.bff.dto.navio;

import java.math.BigDecimal;

import com.eip.modules.logistics.domain.model.NavioTipo;
import com.eip.modules.logistics.domain.model.UnidadeCapacidade;

/**
 * Corpo de POST/PUT do navio. Os campos de especificação (owner a deadweight) são opcionais: em edição,
 * valor nulo preserva o atual. {@code version} é obrigatório em PUT.
 */
public record NavioEntradaDTO(
        String name,
        String imoNumber,
        String flagCode,
        NavioTipo vesselType,
        BigDecimal capacity,
        UnidadeCapacidade capacityUnit,
        String operatorId,
        String voyageNumber,
        Long version,
        String owner,
        Integer yearBuilt,
        BigDecimal length,
        BigDecimal beam,
        BigDecimal draft,
        BigDecimal grossTonnage,
        BigDecimal deadweight) {
}
