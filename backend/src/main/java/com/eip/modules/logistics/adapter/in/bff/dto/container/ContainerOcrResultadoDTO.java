package com.eip.modules.logistics.adapter.in.bff.dto.container;

import java.util.List;

/** Resultado do OCR de um anexo. {@code ocrDisponivel} falso: a extracao falhou e o arquivo foi mantido. */
public record ContainerOcrResultadoDTO(
        String arquivoId,
        String docKind,
        boolean ocrDisponivel,
        int score,
        boolean needsReview,
        List<String> discrepancias,
        List<ContainerOcrSugestaoDTO> sugestoes) {
}
