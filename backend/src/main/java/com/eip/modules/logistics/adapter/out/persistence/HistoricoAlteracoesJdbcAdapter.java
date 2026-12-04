package com.eip.modules.logistics.adapter.out.persistence;

import java.sql.Timestamp;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import com.eip.modules.logistics.domain.model.HistoricoAlteracao;
import com.eip.modules.logistics.domain.model.HistoricoAlteracao.Pagina;
import com.eip.modules.logistics.domain.model.HistoricoAlteracao.Tipo;
import com.eip.modules.logistics.domain.port.out.HistoricoAlteracoesRepository;

/**
 * Adapter JDBC do historico de alteracoes ({@code logistics_historico_alteracao}, V51).
 * Executa na transacao do chamador, onde o filtro de tenant ja foi aplicado (RLS FORCE);
 * o {@code organization_id} tambem e filtrado explicitamente.
 */
@Repository
class HistoricoAlteracoesJdbcAdapter implements HistoricoAlteracoesRepository {

    private final JdbcTemplate jdbc;

    HistoricoAlteracoesJdbcAdapter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void inserir(HistoricoAlteracao r) {
        jdbc.update("INSERT INTO logistics_historico_alteracao"
                + " (id, organization_id, entity_type, entity_id, user_id, action, changed_fields, created_at)"
                + " VALUES (?, ?, ?, ?, ?, ?, ?::jsonb, ?)",
                r.id(), r.organizationId(), r.entityType().name(), r.entityId(), r.userId(), r.action(),
                r.changedFieldsJson(), Timestamp.from(r.createdAt().toInstant()));
    }

    @Override
    public Pagina listar(UUID organizationId, Tipo entityType, UUID entityId, int page, int size) {
        int safeSize = Math.max(1, Math.min(size, 200));
        int safePage = Math.max(0, page);
        Long total = jdbc.queryForObject("SELECT count(*) FROM logistics_historico_alteracao"
                + " WHERE organization_id = ? AND entity_type = ? AND entity_id = ?",
                Long.class, organizationId, entityType.name(), entityId);
        List<HistoricoAlteracao> items = jdbc.query("SELECT id, organization_id, entity_type, entity_id, user_id,"
                + " action, changed_fields::text AS changed_fields, created_at"
                + " FROM logistics_historico_alteracao"
                + " WHERE organization_id = ? AND entity_type = ? AND entity_id = ?"
                + " ORDER BY created_at DESC, id DESC LIMIT ? OFFSET ?",
                (rs, i) -> new HistoricoAlteracao(
                        rs.getObject("id", UUID.class),
                        rs.getObject("organization_id", UUID.class),
                        Tipo.valueOf(rs.getString("entity_type")),
                        rs.getObject("entity_id", UUID.class),
                        rs.getObject("user_id", UUID.class),
                        rs.getString("action"),
                        rs.getString("changed_fields"),
                        rs.getObject("created_at", java.time.OffsetDateTime.class)),
                organizationId, entityType.name(), entityId, safeSize, (long) safePage * safeSize);
        return new Pagina(items, total == null ? 0 : total, safePage, safeSize);
    }
}
