package com.eip.modules.logistics.adapter.in.bff.dto.embarque;

/**
 * Vinculos do embarque com documentos do Customs (ids como texto UUID). O PUT substitui os seis
 * vinculos: campo ausente ou vazio remove o vinculo.
 */
public record DocumentacaoInput(
        String dueId,
        String reId,
        String invoiceId,
        String packingListId,
        String certificateId,
        String billOfLadingId) {
}
