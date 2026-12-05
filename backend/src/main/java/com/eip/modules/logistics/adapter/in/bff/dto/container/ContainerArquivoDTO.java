package com.eip.modules.logistics.adapter.in.bff.dto.container;

import java.time.Instant;

import com.fasterxml.jackson.annotation.JsonInclude;

/** Anexo do container (metadados). {@code ocrExecutado} indica se ha resultado de OCR gravado. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ContainerArquivoDTO(
        String id,
        String containerId,
        String docKind,
        String fileName,
        String mime,
        long sizeBytes,
        String uploadedBy,
        Instant uploadedAt,
        boolean ocrExecutado) {
}
