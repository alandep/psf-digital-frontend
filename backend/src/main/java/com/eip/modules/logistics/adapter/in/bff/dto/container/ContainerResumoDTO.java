package com.eip.modules.logistics.adapter.in.bff.dto.container;

import java.time.Instant;

import com.eip.modules.logistics.domain.model.ContainerSize;
import com.eip.modules.logistics.domain.model.ContainerStatus;
import com.eip.modules.logistics.domain.model.EquipmentType;
import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * Linha da lista de containers (docs/containers-contract.md, secao 3). Campos ausentes sao omitidos do JSON e
 * representam Sem_Dados (por exemplo {@code location} sem porto cadastrado).
 *
 * @param freeDaysRemaining Free Days restantes (Formula F4)
 * @param demurrageRisk risco de demurrage (Formula F5)
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ContainerResumoDTO(
        String id,
        String containerNumber,
        ContainerSize size,
        EquipmentType equipmentType,
        ContainerStatus status,
        String location,
        String vesselId,
        String vesselName,
        String bookingNumber,
        String shipmentId,
        String shipmentNumber,
        int freeDays,
        int freeDaysRemaining,
        boolean demurrageRisk,
        Instant updatedAt,
        long version) {
}
