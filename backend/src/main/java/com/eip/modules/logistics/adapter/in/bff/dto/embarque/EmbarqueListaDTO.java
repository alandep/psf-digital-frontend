package com.eip.modules.logistics.adapter.in.bff.dto.embarque;

import java.util.List;

/** Page of shipments plus the summary and alerts of the whole filtered set. */
public record EmbarqueListaDTO(
        List<EmbarqueDTO> items,
        EmbarqueResumoDTO resumo,
        List<EmbarqueAlertaDTO> alertas,
        int page,
        int size,
        long totalElements,
        int totalPages) {
}
