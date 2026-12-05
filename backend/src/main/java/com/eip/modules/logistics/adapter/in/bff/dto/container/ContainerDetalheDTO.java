package com.eip.modules.logistics.adapter.in.bff.dto.container;

import java.time.Instant;

import com.eip.modules.logistics.domain.model.ContainerSize;
import com.eip.modules.logistics.domain.model.ContainerStatus;
import com.eip.modules.logistics.domain.model.EquipmentType;
import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * Detalhe do container: os campos de {@link ContainerResumoDTO} (o tipo TS {@code ContainerDetalhe} estende
 * {@code ContainerResumo}) mais as abas Informacoes, Datas e Demurrage. O resumo de IA vem de
 * {@code GET /{id}/ia}; no detalhe so aparece quando ja existe em cache.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ContainerDetalheDTO(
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
        long version,
        ContainerInformacoesDTO informacoes,
        ContainerDatasDTO datas,
        ContainerDemurrageDTO demurrage,
        ContainerIaDTO ia) {
}
