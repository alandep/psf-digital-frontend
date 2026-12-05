package com.eip.modules.logistics.adapter.in.bff.dto.navio;

import java.math.BigDecimal;
import java.time.LocalDate;

import com.eip.modules.logistics.domain.model.NavioStatus;
import com.eip.modules.logistics.domain.model.NavioTipo;
import com.eip.modules.logistics.domain.model.UnidadeCapacidade;

/**
 * Linha da lista de navios (docs/navios-contract.md). {@code location} e o "Último porto registrado" e fica
 * nulo (Sem_Dados) sem escala registrada; {@code eta} e o da Viagem_Atual.
 */
public record NavioResumoDTO(
        String id,
        String name,
        String imoNumber,
        String flagCode,
        String flagName,
        NavioTipo vesselType,
        BigDecimal capacity,
        UnidadeCapacidade capacityUnit,
        String operatorId,
        String operatorName,
        String location,
        LocalDate eta,
        NavioStatus status,
        boolean delayed,
        int delayDays,
        int linkedShipmentsCount,
        long version) {
}