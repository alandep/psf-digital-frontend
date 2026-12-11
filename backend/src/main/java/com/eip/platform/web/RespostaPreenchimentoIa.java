package com.eip.platform.web;

import java.util.List;

/**
 * Resposta comum dos endpoints "Preencher com IA" (OCR de documento ou descricao em texto), consumida pelo componente
 * {@code app-preencher-com-ia}. {@code ocrStatus}: CONCLUIDO, FALHA ou SEM_FRANQUIA.
 */
public record RespostaPreenchimentoIa(String ocrStatus, int score, boolean needsReview, List<String> messages,
        List<Sugestao> suggestions) {

    /** {@code value} nulo = lido mas nao aplicavel (ver {@code warning}). */
    public record Sugestao(String field, String readText, String value, String warning) {
    }

    public static RespostaPreenchimentoIa falha(String status, String mensagem) {
        return new RespostaPreenchimentoIa(status, 0, true, List.of(mensagem), List.of());
    }
}
