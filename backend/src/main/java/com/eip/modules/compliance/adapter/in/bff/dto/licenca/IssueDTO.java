package com.eip.modules.compliance.adapter.in.bff.dto.licenca;

import com.fasterxml.jackson.annotation.JsonInclude;

/** Pendencia da validacao de exportacao, com o registro de origem. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record IssueDTO(String type, String description, String sourceKind, String sourceId) {
}