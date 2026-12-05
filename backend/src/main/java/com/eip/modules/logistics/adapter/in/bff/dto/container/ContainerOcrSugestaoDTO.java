package com.eip.modules.logistics.adapter.in.bff.dto.container;

import com.fasterxml.jackson.annotation.JsonInclude;

/** Sugestao do OCR; so altera o container quando o usuario a aplica explicitamente. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ContainerOcrSugestaoDTO(String campo, String valorAtual, String valorSugerido, double confianca) {
}
