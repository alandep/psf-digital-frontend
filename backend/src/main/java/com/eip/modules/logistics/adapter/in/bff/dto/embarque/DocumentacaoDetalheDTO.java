package com.eip.modules.logistics.adapter.in.bff.dto.embarque;

import java.time.LocalDate;
import java.util.List;

/**
 * Aba Documentacao do embarque: os mesmos campos de {@link DocumentacaoDTO} (ids dos vinculos e
 * contagem de obrigatorios) mais {@code documentos}, com numero, status e vigencia lidos do
 * Customs. Nada e copiado para o embarque.
 */
public record DocumentacaoDetalheDTO(
        String dueId,
        String reId,
        String invoiceId,
        String packingListId,
        String certificateId,
        String billOfLadingId,
        Integer documentosObrigatorios,
        Integer documentosPresentes,
        List<DocumentoVinculadoDTO> documentos) {

    /**
     * Documento vinculado. {@code tipo}: DUE, RE, INVOICE, PACKING_LIST, CERTIFICADO ou BL;
     * {@code vigencia} so existe para tipos com validade (certificado), senao {@code null}.
     */
    public record DocumentoVinculadoDTO(String tipo, String id, String numero, String status, LocalDate vigencia) {
    }
}
