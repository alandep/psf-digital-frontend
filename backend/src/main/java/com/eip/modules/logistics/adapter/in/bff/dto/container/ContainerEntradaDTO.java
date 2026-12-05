package com.eip.modules.logistics.adapter.in.bff.dto.container;

import java.math.BigDecimal;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Corpo de {@code POST} e {@code PUT /bff/logistica/containers}. Identificadores e vocabularios chegam como texto
 * e sao validados no servico (422 com o campo). Com {@code shipmentId} informado, navio, booking, shipper,
 * consignee e commodity devem coincidir com o embarque (ou ficam preenchidos por ele). {@code version} e
 * obrigatorio na edicao.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ContainerEntradaDTO(
        String containerNumber,
        String size,
        String equipmentType,
        String shipmentId,
        String vesselId,
        String bookingNumber,
        String billOfLadingId,
        String commodityId,
        String shipperId,
        String consigneeId,
        BigDecimal grossWeight,
        String sealNumber,
        String originPortId,
        String destinationPortId,
        Integer freeDays,
        BigDecimal demurrageDailyRate,
        BigDecimal detentionDailyRate,
        Integer detentionFreeDays,
        Long version) {
}
