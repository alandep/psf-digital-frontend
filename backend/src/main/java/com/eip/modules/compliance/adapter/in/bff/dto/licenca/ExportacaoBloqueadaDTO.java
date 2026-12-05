package com.eip.modules.compliance.adapter.in.bff.dto.licenca;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;

/** Exportacao bloqueada (Formula F12) com os motivos e seus registros de origem. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ExportacaoBloqueadaDTO(String exportId, String exportReference, List<MotivoBloqueioDTO> reasons) {
}
