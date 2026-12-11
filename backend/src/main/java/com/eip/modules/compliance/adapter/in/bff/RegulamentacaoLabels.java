package com.eip.modules.compliance.adapter.in.bff;

import java.util.Map;

/** Rotulos pt-BR dos vocabularios de Regulamentacao (mesmos do frontend). */
final class RegulamentacaoLabels {

    private static final Map<String, String> CATEGORIA = Map.ofEntries(Map.entry("ADUANEIRA", "Aduaneira"),
            Map.entry("FISCAL", "Fiscal"), Map.entry("SANITARIA", "Sanit\u00e1ria"),
            Map.entry("FITOSSANITARIA", "Fitossanit\u00e1ria"), Map.entry("AMBIENTAL", "Ambiental"),
            Map.entry("CAMBIAL", "Cambial"), Map.entry("SEGURANCA_ALIMENTAR", "Seguran\u00e7a alimentar"),
            Map.entry("QUALIDADE", "Qualidade"), Map.entry("ESG", "ESG"),
            Map.entry("CERTIFICACOES", "Certifica\u00e7\u00f5es"), Map.entry("ROTULAGEM", "Rotulagem"),
            Map.entry("EMBALAGEM", "Embalagem"));
    private static final Map<String, String> TIPO = Map.of("LEI", "Lei", "DECRETO", "Decreto", "RESOLUCAO",
            "Resolu\u00e7\u00e3o", "PORTARIA", "Portaria", "INSTRUCAO_NORMATIVA", "Instru\u00e7\u00e3o normativa",
            "NORMA_TECNICA", "Norma t\u00e9cnica", "ACORDO_COMERCIAL", "Acordo comercial", "POLITICA_INTERNA",
            "Pol\u00edtica interna", "EXIGENCIA_CLIENTE", "Exig\u00eancia de cliente", "OUTRO", "Outro");
    private static final Map<String, String> STATUS = Map.of("RASCUNHO", "Rascunho", "EM_REVISAO",
            "Em revis\u00e3o", "ATIVA", "Ativa", "SUSPENSA", "Suspensa", "REVOGADA", "Revogada", "EXPIRADA",
            "Expirada", "SUBSTITUIDA", "Substitu\u00edda", "ARQUIVADA", "Arquivada");
    private static final Map<String, String> CRITICIDADE = Map.of("BAIXA", "Baixa", "MEDIA", "M\u00e9dia", "ALTA",
            "Alta", "CRITICA", "Cr\u00edtica");

    private RegulamentacaoLabels() {
    }

    static String categoria(String v) {
        return CATEGORIA.getOrDefault(v, v);
    }

    static String tipo(String v) {
        return TIPO.getOrDefault(v, v);
    }

    static String status(String v) {
        return STATUS.getOrDefault(v, v);
    }

    static String criticidade(String v) {
        return CRITICIDADE.getOrDefault(v, v);
    }
}
