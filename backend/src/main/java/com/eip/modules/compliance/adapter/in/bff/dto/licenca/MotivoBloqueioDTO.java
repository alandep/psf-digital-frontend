package com.eip.modules.compliance.adapter.in.bff.dto.licenca;

import com.fasterxml.jackson.annotation.JsonInclude;

/** Motivo de bloqueio de uma exportacao (Formula F12): regra, descricao e registro de origem. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record MotivoBloqueioDTO(String rule, String description, String sourceKind, String sourceId) {
}