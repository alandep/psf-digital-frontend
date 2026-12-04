package com.eip.modules.logistics.adapter.in.bff.dto.embarque;

/** Linked documents of a shipment (ids of the customs records, null when absent). */
public record DocumentacaoDTO(
        String dueId,
        String reId,
        String invoiceId,
        String packingListId,
        String certificateId,
        String billOfLadingId,
        Integer documentosObrigatorios,
        Integer documentosPresentes) {
}
