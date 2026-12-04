package com.eip.modules.logistics.adapter.in.bff.dto.embarque;

import java.util.List;

/** Campos das sugestoes do OCR aceitos explicitamente pelo usuario. */
public record OcrAplicarInput(List<String> campos) {
}
