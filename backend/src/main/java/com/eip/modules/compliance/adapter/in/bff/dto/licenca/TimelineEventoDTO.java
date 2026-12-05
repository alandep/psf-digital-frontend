package com.eip.modules.compliance.adapter.in.bff.dto.licenca;

import java.time.Instant;

import com.fasterxml.jackson.annotation.JsonInclude;

/** Evento da Timeline_Licenca (append-only). {@code origin} e "EIP" ou o nome do orgao. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record TimelineEventoDTO(String event, Instant occurredAt, String userName, String origin, String details) {
}
