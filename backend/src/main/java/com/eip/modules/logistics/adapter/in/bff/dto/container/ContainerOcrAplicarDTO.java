package com.eip.modules.logistics.adapter.in.bff.dto.container;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/** Corpo de {@code POST /{id}/arquivos/{arquivoId}/ocr/aplicar}: campos das sugestoes aceitos pelo usuario. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ContainerOcrAplicarDTO(List<String> campos, Long version) {
}
