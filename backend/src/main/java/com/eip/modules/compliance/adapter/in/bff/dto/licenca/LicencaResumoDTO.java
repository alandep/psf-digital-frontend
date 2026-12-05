package com.eip.modules.compliance.adapter.in.bff.dto.licenca;

import java.time.LocalDate;

import com.eip.modules.compliance.domain.model.LicencaStatus;
import com.eip.modules.compliance.domain.model.LicencaTipo;
import com.eip.modules.compliance.domain.model.Risco;
import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * Linha da lista de licencas (docs/licencas-contract.md). Campos ausentes sao omitidos (Sem_Dados).
 *
 * @param licenseNumber numero interno LIC-AAAA-NNNNN
 * @param effectiveStatus Status_Efetivo_Licenca (Formula F6)
 * @param daysToExpiry dias ate a validade (negativo se vencida)
 * @param complianceScore score 0-100 (Formula F8); ausente = Sem_Dados
 * @param risk risco (Formula F9); ausente = Sem_Dados
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record LicencaResumoDTO(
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
        long version) {
}