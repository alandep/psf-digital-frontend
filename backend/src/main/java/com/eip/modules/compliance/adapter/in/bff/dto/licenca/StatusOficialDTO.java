package com.eip.modules.compliance.adapter.in.bff.dto.licenca;

import com.fasterxml.jackson.annotation.JsonInclude;

/** Ultimo status oficial lido no orgao (consulta somente leitura). */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record StatusOficialDTO(String status, String source, String environment, java.time.Instant queriedAt) {
}