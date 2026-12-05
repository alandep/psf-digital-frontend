package com.eip.modules.compliance.adapter.in.bff.dto.licenca;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;

/** Pagina da lista de licencas. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record LicencaPaginaDTO(List<LicencaResumoDTO> content, int page, int size, long totalElements) {
}