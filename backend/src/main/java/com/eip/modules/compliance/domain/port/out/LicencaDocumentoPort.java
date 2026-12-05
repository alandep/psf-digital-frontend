package com.eip.modules.compliance.domain.port.out;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Outbound port dos anexos da licenca ({@code licenca_documento}, V73 + V77). Restrita ao Tenant. */
public interface LicencaDocumentoPort {

    String OCR_NAO_EXECUTADO = "NAO_EXECUTADO";
    String OCR_CONCLUIDO = "CONCLUIDO";
    String OCR_FALHA = "FALHA";
    String OCR_SEM_FRANQUIA = "SEM_FRANQUIA";

    /** Anexo; {@code ocrSugestoes} e o JSON do ultimo OCR (nulo antes da primeira extracao). */
    record Documento(UUID id, UUID licencaId, String storageKey, String storageUri, String nome, String contentType,
            long tamanhoBytes, String ocrStatus, String ocrSugestoes, UUID enviadoPor, Instant enviadoEm) {
    }

    void inserir(UUID org, Documento d);

    /** Anexos da licenca, do mais antigo para o mais novo. */
    List<Documento> listar(UUID org, UUID licencaId);

    Optional<Documento> buscar(UUID org, UUID licencaId, UUID docId);

    void atualizarOcr(UUID org, UUID docId, String ocrStatus, String ocrSugestoes);
}
