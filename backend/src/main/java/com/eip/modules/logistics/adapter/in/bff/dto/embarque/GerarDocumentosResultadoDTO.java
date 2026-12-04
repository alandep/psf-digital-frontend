package com.eip.modules.logistics.adapter.in.bff.dto.embarque;

import java.util.List;

/**
 * Resultado de "Gerar Documentos": rascunhos criados, documentos ja vinculados que foram
 * reaproveitados e documentos omitidos por falta de dado no embarque. {@code documento} vale
 * DUE, INVOICE, PACKING_LIST ou BL.
 */
public record GerarDocumentosResultadoDTO(
        List<DocumentoGeradoDTO> criados,
        List<DocumentoGeradoDTO> reutilizados,
        List<OmitidoDTO> omitidos) {

    /** Documento criado ou reutilizado, com id, numero e status do Customs. */
    public record DocumentoGeradoDTO(String documento, String id, String numero, String status) {
    }

    /** Documento nao gerado e os campos do embarque que faltam (nomes do {@code EmbarqueDTO}). */
    public record OmitidoDTO(String documento, List<String> camposFaltantes) {
    }
}
