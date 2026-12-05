package com.eip.modules.compliance.adapter.in.bff.dto.licenca;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import com.eip.modules.compliance.domain.model.LicencaStatus;
import com.eip.modules.compliance.domain.model.LicencaTipo;
import com.eip.modules.compliance.domain.model.Risco;
import com.fasterxml.jackson.annotation.JsonInclude;

/** Detalhe da licenca: os campos de {@link LicencaResumoDTO} mais os do cadastro e as verificacoes. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record LicencaDetalheDTO(
        String id,
        String licenseNumber,
        String officialNumber,
        LicencaTipo licenseType,
        String companyId,
        String companyName,
        String productId,
        String productName,
        String destinationCountryCode,
        String destinationCountryName,
        String regulatoryBodyId,
        String regulatoryBodyAcronym,
        LicencaStatus effectiveStatus,
        LocalDate expiryDate,
        Long daysToExpiry,
        Integer complianceScore,
        Risco risk,
        StatusOficialDTO officialStatus,
        long version,
        LocalDate issueDate,
        String responsibleId,
        String responsibleName,
        String exportId,
        String exportReference,
        String contractId,
        String productCode,
        String notes,
        Instant scoreCalculatedAt,
        List<VerificacaoDTO> verificacoes) {
}