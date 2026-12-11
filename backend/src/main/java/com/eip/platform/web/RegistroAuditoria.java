package com.eip.platform.web;

import java.util.UUID;

/** Grava eventos da Trilha de Auditoria. Implementado pelo modulo compliance (tabela {@code audit_event}). */
public interface RegistroAuditoria {

    record Evento(UUID organizacao, UUID usuario, String acao, String modulo, String entidade, String entidadeId,
            String descricao, String metodo, String caminho, int status, String ip, String userAgent, long duracaoMs,
            String correlationId) {
    }

    /** Nunca propaga erro: falha de auditoria nao pode quebrar a operacao do usuario. */
    void registrar(Evento e);
}
