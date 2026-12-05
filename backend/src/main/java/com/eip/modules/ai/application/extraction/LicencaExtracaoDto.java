package com.eip.modules.ai.application.extraction;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Licenca regulatoria (licenca de exportacao, registro especial, sanitaria etc.) extraida de documento
 * digitalizado. Todos os campos sao opcionais: o que nao consta no documento fica {@code null}. Datas em
 * ISO (yyyy-MM-dd).
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record LicencaExtracaoDto(
        String officialNumber,
        String regulatoryBody,
        String productName,
        String destinationCountry,
        String issueDate,
        String expiryDate) {
}
