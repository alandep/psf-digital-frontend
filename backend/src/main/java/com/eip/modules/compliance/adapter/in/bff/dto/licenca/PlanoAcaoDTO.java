package com.eip.modules.compliance.adapter.in.bff.dto.licenca;

import java.time.LocalDate;

import com.eip.modules.compliance.domain.model.PlanoAcaoPrioridade;
import com.eip.modules.compliance.domain.model.PlanoAcaoStatus;
import com.fasterxml.jackson.annotation.JsonInclude;

/** Plano de acao de uma licenca. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record PlanoAcaoDTO(
        String id,
        String title,
        String description,
        String responsibleId,
        String responsibleName,
        LocalDate dueDate,
        PlanoAcaoPrioridade priority,
        PlanoAcaoStatus status,
        long version) {
}
