package com.eip.modules.logistics.adapter.in.bff.dto.embarque;

import java.util.List;
import java.util.UUID;

/**
 * Resultado do OCR de um anexo. {@code ocrDisponivel} falso indica falha ou franquia de IA esgotada: o
 * arquivo foi mantido e a causa segue em {@code discrepancias}.
 */
public record OcrResultadoDTO(UUID arquivoId, String docKind, boolean ocrDisponivel, int score,
        boolean needsReview, List<String> discrepancias, List<OcrSugestaoDTO> sugestoes) {
}
