package com.eip.modules.compliance.adapter.in.bff.dto.licenca;

import com.fasterxml.jackson.annotation.JsonInclude;

/** Resumo de "Sincronizar" (consulta somente leitura aos orgaos). */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record SincronizacaoResumoDTO(int consulted, int updated, int withoutIntegration, int failed,
        boolean notConfigured) {
}
