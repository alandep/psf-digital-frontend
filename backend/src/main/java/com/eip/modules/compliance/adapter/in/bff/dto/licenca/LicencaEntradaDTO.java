package com.eip.modules.compliance.adapter.in.bff.dto.licenca;

import java.time.LocalDate;

import com.eip.modules.compliance.domain.model.LicencaTipo;
import com.fasterxml.jackson.annotation.JsonInclude;

/** Corpo de cadastro e edicao de licenca (POST/PUT). {@code version} so na edicao. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record LicencaEntradaDTO(
        String officialNumber,
        LicencaTipo licenseType,
        String companyId,
        String productId,
        String destinationCountryCode,
        String regulatoryBodyId,
        LocalDate issueDate,
        LocalDate expiryDate,
        String responsibleId,
        String exportId,
        String contractId,
        String notes,
        Long version) {
}
