package com.eip.modules.logistics.adapter.in.bff.dto.container;

import java.math.BigDecimal;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * KPIs de containers (Formula F5).
 *
 * @param custoDemurrageTotal soma dos custos acumulados dos Container_Ativo, em USD com duas casas
 * @param custoMoeda sempre {@code USD}
 * @param dwellTimeMedio media em dias com uma casa decimal; ausente = Sem_Dados
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ContainerKpisDTO(
        long totalAtivos,
        long riscoDemurrage,
        BigDecimal custoDemurrageTotal,
        String custoMoeda,
        BigDecimal dwellTimeMedio) {
}
