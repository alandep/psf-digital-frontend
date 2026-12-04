package com.eip.modules.logistics.adapter.in.bff.dto.embarque;

import java.time.OffsetDateTime;
import java.util.UUID;

/** Metadados de um anexo do embarque. */
public record ArquivoDTO(UUID id, UUID embarqueId, String docKind, String fileName, String mime, long sizeBytes,
        UUID uploadedBy, OffsetDateTime uploadedAt, boolean ocrExecutado) {
}
