package com.eip.modules.logistics.adapter.in.bff.dto.container;

import java.math.BigDecimal;

import com.fasterxml.jackson.annotation.JsonInclude;

/** Aba Informacoes do detalhe do container: cada cadastro referenciado com identificador e nome. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ContainerInformacoesDTO(
        String shipperId,
        String shipperName,
        String consigneeId,
        String consigneeName,
        String commodityId,
        String commodityName,
        BigDecimal grossWeight,
        String sealNumber,
        String billOfLadingId,
        String billOfLadingNumber,
        String originPortId,
        String originPortName,
        String destinationPortId,
        String destinationPortName,
        String exportId,
        String exportReference) {
}
