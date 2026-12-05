package com.eip.modules.compliance.adapter.in.bff.dto.licenca;

import java.time.LocalDate;

import com.eip.modules.compliance.domain.model.RestricaoSeveridade;
import com.eip.modules.compliance.domain.model.RestricaoTipo;
import com.fasterxml.jackson.annotation.JsonInclude;

/** Restricao regulatoria (pais x produto). */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record RestricaoDTO(
        String id,
        String countryCode,
        String countryName,
        String productId,
        String productName,
        RestricaoTipo type,
        RestricaoSeveridade severity,
        String description,
        LocalDate startDate,
        LocalDate endDate,
        String source,
        String sourceUrl) {
}
