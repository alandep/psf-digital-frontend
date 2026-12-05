package com.eip.modules.compliance.adapter.in.bff.dto.licenca;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;

/** Resultado de Validar Exportacao: score agregado (ausente = Sem_Dados), canProceed e pendencias. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ValidacaoExportacaoDTO(Integer score, boolean canProceed, List<IssueDTO> issues) {
}
