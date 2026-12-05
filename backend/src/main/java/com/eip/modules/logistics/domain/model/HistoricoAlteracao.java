package com.eip.modules.logistics.domain.model;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Registro imutavel do historico de alteracoes de uma entidade logistica.
 *
 * @param changedFieldsJson objeto JSON com os campos alterados (ex.: {@code {"status":{"de":"A","para":"B"}}})
 */
public record HistoricoAlteracao(
        UUID id,
        UUID organizationId,
        Tipo entityType,
        UUID entityId,
        UUID userId,
        String action,
        String changedFieldsJson,
        OffsetDateTime createdAt) {

    /** Tipos de entidade auditaveis. */
    public enum Tipo { EMBARQUE, PORTO, TRANSPORTADORA, NAVIO, CONTAINER }

    /** Pagina de resultados, mais recentes primeiro. */
    public record Pagina(java.util.List<HistoricoAlteracao> items, long total, int page, int size) {
    }
}
