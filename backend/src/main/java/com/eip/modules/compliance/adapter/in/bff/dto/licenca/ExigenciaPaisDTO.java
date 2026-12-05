package com.eip.modules.compliance.adapter.in.bff.dto.licenca;

import com.fasterxml.jackson.annotation.JsonInclude;

/** Exigencia de certificado do pais e do NCM; {@code missing} = "Ausente" (sem certificado vigente). */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ExigenciaPaisDTO(
        String certificateType,
        String level,
        String issuingBody,
        Integer estimatedDays,
        Integer validityMonths,
        String currentCertificateId,
        boolean missing) {
}
