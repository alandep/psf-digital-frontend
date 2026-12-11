package com.eip.modules.ai.application.extraction;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Regulamentacao (lei, decreto, portaria, norma tecnica etc.) extraida de documento digitalizado. Todos os campos sao
 * opcionais: o que nao consta no documento fica {@code null}. Datas em ISO (yyyy-MM-dd). A IA so sugere; o usuario
 * revisa e confirma no formulario.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record RegulamentacaoExtracaoDto(
        String officialNumber,
        String title,
        String description,
        String country,
        String regulatoryBody,
        String category,
        String regulationType,
        String publicationDate,
        String effectiveStartDate,
        String effectiveEndDate,
        String officialUrl) {
}
