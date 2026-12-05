package com.eip.modules.compliance.adapter.in.bff.dto.licenca;

import java.time.Instant;
import java.util.List;

import com.eip.modules.compliance.domain.model.VerificacaoStatus;
import com.eip.modules.compliance.domain.model.VerificacaoTipo;
import com.fasterxml.jackson.annotation.JsonInclude;

/** Verificacao de compliance mais recente de um tipo (Formula F8). */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record VerificacaoDTO(
        VerificacaoTipo type,
        VerificacaoStatus status,
        boolean applicable,
        int riskPoints,
        List<OrigemDTO> sources,
        Instant checkedAt,
        String checkedBy,
        String notes) {
}