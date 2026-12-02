package com.eip.modules.ai.application.extraction;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Certificado de exportacao (fitossanitario, origem, sanitario etc.) extraido de documento digitalizado.
 * Todos os campos sao opcionais: o que nao consta no documento fica {@code null}.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record CertificadoExportacaoDto(
        String certificateNumber,
        String certificateType,
        String issuingAuthority,
        String issueDate,
        String expiryDate,
        String productName,
        String ncm,
        String destinationCountry,
        String exporterName,
        String importerName,
        String lotNumber) {
}