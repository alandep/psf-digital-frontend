package com.eip.modules.logistics.domain.port.out;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Outbound port: metadados dos anexos do container ({@code container_arquivo}, V66). Restrita ao Tenant. */
public interface ContainerArquivoPort {

    /** Anexo; {@code ocrJson} e o resultado do ultimo OCR (nulo antes da primeira extracao). */
    record Arquivo(UUID id, UUID containerId, UUID organizationId, String docKind, String fileName, String mime,
            long sizeBytes, String storageKey, String storageUri, String ocrJson, UUID uploadedBy,
            OffsetDateTime uploadedAt) {
    }

    void inserir(Arquivo arquivo);

    /** Anexos do container, do mais antigo para o mais novo. */
    List<Arquivo> listar(UUID org, UUID containerId);

    Optional<Arquivo> buscar(UUID org, UUID containerId, UUID arquivoId);

    void atualizarOcr(UUID org, UUID arquivoId, String ocrJson);
}
