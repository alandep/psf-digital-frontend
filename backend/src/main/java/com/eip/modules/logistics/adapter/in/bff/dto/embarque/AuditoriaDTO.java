package com.eip.modules.logistics.adapter.in.bff.dto.embarque;

import java.time.Instant;

/** Audit trail summary of a shipment (real user names, never placeholders). */
public record AuditoriaDTO(
        String createdBy,
        String createdByName,
        Instant createdAt,
        String updatedBy,
        String updatedByName,
        Instant updatedAt) {
}
