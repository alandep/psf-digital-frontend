package com.eip.modules.compliance.domain.port.out;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Leitura da Trilha de Auditoria: {@code audit_event} (acoes de negocio) + {@code security_event} (seguranca). */
public interface TrilhaAuditoriaPort {

    /** {@code acaoBruta}/{@code tipoRecurso}: valores originais (eventos anteriores ao registro automatico). */
    record Linha(String id, String origem, Instant quando, UUID usuarioId, String usuarioNome, String usuarioEmail, String acao,
            String acaoBruta, String modulo, String tipoRecurso, String entidadeId, String descricao, String metodo, String caminho,
            Integer status, String ip, String userAgent, Integer duracaoMs, String correlationId) {
    }

    record Usuario(UUID id, String nome, String email) {
    }

    List<Linha> listar(UUID org, Instant desde, Instant ate, int limite);

    List<Usuario> usuarios(UUID org);
}
