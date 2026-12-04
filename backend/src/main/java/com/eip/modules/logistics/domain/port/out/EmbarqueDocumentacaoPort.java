package com.eip.modules.logistics.domain.port.out;

import java.util.Optional;
import java.util.UUID;

/**
 * Outbound port: vinculo entre o embarque e os documentos do Customs, sem copiar dados do
 * documento. O vinculo fica no embarque ({@code embarque.due_id}, {@code re_id}, {@code invoice_id},
 * {@code packing_list_id}, {@code certificate_id}, {@code bill_of_lading_id}); BL e Packing List
 * tambem apontam para o embarque por {@code embarque_id}. Toda operacao e restrita ao Tenant.
 */
public interface EmbarqueDocumentacaoPort {

    /** Ids dos documentos vinculados (nulo = sem vinculo). */
    record Vinculos(UUID dueId, UUID reId, UUID invoiceId, UUID packingListId, UUID certificateId,
            UUID billOfLadingId) {
    }

    /** Trava a linha do embarque ate o fim da transacao (serializa geracoes concorrentes). */
    void bloquear(UUID org, UUID embarqueId);

    /** Packing List que aponta para o embarque por {@code packing_list.embarque_id}. */
    Optional<UUID> packingListDoEmbarque(UUID org, UUID embarqueId);

    /** BL que aponta para o embarque por {@code bill_of_lading.embarque_id}. */
    Optional<UUID> billOfLadingDoEmbarque(UUID org, UUID embarqueId);

    /** Packing List ja gerada para a invoice (uma por invoice). */
    Optional<UUID> packingListDaInvoice(UUID org, UUID invoiceId);

    /** Substitui os vinculos do embarque pelos informados (nulo remove o vinculo). */
    void gravar(UUID org, UUID userId, UUID embarqueId, Vinculos vinculos);
}
