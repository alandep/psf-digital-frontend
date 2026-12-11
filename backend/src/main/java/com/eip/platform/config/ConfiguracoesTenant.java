package com.eip.platform.config;

/**
 * Leitura das Configuracoes do Sistema do Tenant atual (tela Admin > Configuracoes). Implementada pelo modulo
 * {@code configuracoes}; os modulos dependem so desta interface. Sem Tenant no contexto, devolve o padrao.
 */
public interface ConfiguracoesTenant {

    String valor(String chave, String padrao);

    default boolean ativo(String chave, boolean padrao) {
        String v = valor(chave, null);
        return v == null ? padrao : Boolean.parseBoolean(v);
    }

    default int inteiro(String chave, int padrao) {
        String v = valor(chave, null);
        try {
            return v == null ? padrao : Integer.parseInt(v.trim());
        } catch (NumberFormatException e) {
            return padrao;
        }
    }

    /** Chaves usadas fora do modulo de configuracoes. */
    final class Chaves {
        public static final String IA_ASSISTENTE = "ia.assistente_ativo";
        public static final String OCR_ATIVO = "documentos.ocr_ativo";
        public static final String EMAIL_AUTOMACAO = "notificacoes.email_habilitado";
        public static final String WEBHOOK_TIMEOUT = "integracoes.webhook_timeout_seg";
        public static final String ANTECEDENCIA_DOCS = "logistica.antecedencia_documentos_dias";
        public static final String META_MARGEM = "financeiro.meta_margem_pct";

        private Chaves() {
        }
    }
}
