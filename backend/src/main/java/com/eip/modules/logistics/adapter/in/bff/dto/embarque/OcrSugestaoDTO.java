package com.eip.modules.logistics.adapter.in.bff.dto.embarque;

/** Sugestao do OCR para um campo do embarque; so altera o embarque quando o usuario a aceita. */
public record OcrSugestaoDTO(String campo, String valorAtual, String valorSugerido, double confianca) {
}
