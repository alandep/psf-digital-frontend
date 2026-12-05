package com.eip.modules.compliance.adapter.in.bff.dto.licenca;

import java.math.BigDecimal;

import com.fasterxml.jackson.annotation.JsonInclude;

/** KPIs de licencas (Formula F7) e exportacoes bloqueadas (Formula F12). */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record LicencaKpisDTO(
        long ativas,
        long vencidas,
        long vencendo30Dias,
        long naoConformidades,
        long exportacoesBloqueadas,
        BigDecimal scoreComplianceMedio) {
}