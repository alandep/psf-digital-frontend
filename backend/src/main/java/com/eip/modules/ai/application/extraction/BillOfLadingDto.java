package com.eip.modules.ai.application.extraction;

import java.math.BigDecimal;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Bill of Lading (conhecimento de embarque maritimo) extraido de documento digitalizado. Todos os campos sao
 * opcionais: o que nao consta no documento fica {@code null}. Datas em ISO (yyyy-MM-dd).
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record BillOfLadingDto(
        String blNumber,
        String type,
        String shipper,
        String consignee,
        String notifyParty,
        String vessel,
        String voyage,
        String portLoading,
        String portDischarge,
        String placeDelivery,
        List<String> containers,
        String description,
        BigDecimal grossWeightKg,
        BigDecimal measurementM3,
        String freightTerms,
        String issueDate,
        String shippedOnBoard,
        String observations) {
}