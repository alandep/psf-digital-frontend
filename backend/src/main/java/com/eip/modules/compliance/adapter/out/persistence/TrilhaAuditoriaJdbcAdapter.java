package com.eip.modules.compliance.adapter.out.persistence;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.eip.modules.compliance.domain.port.out.TrilhaAuditoriaPort;
import com.eip.platform.web.RegistroAuditoria;

/**
 * Trilha de Auditoria via JDBC. Grava os eventos do {@code AuditoriaInterceptor} em transacao propria (REQUIRES_NEW,
 * com RLS aplicado pelo RlsAspect) e le {@code audit_event} + {@code security_event} do Tenant.
 */
@Repository
class TrilhaAuditoriaJdbcAdapter implements TrilhaAuditoriaPort, RegistroAuditoria {

    private final JdbcTemplate jdbc;

    TrilhaAuditoriaJdbcAdapter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void registrar(Evento e) {
        jdbc.update("INSERT INTO audit_event (id, organization_id, actor_id, action, resource_type, resource_id, ip, correlation_id,"
                + " occurred_at, http_method, http_path, http_status, modulo, descricao, user_agent, duracao_ms)"
                + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, now(), ?, ?, ?, ?, ?, ?, ?)", UUID.randomUUID(), e.organizacao(), e.usuario(),
                e.acao(), e.entidade(), e.entidadeId(), e.ip(), e.correlationId(), e.metodo(), e.caminho(), e.status(), e.modulo(),
                e.descricao(), e.userAgent(), (int) Math.min(Integer.MAX_VALUE, e.duracaoMs()));
    }

    @Override
    public List<Linha> listar(UUID org, Instant desde, Instant ate, int limite) {
        Timestamp d = desde == null ? Timestamp.from(Instant.parse("2000-01-01T00:00:00Z")) : Timestamp.from(desde);
        Timestamp a = ate == null ? Timestamp.from(Instant.now().plusSeconds(60)) : Timestamp.from(ate);
        return jdbc.query("SELECT * FROM ("
                + " SELECT a.id::text AS id, 'AUDITORIA' AS origem, a.occurred_at AS quando, a.actor_id, u.name, u.email,"
                + "   a.action, a.modulo, a.resource_type, a.resource_id, a.descricao, a.http_method, a.http_path, a.http_status, a.ip,"
                + "   a.user_agent, a.duracao_ms, a.correlation_id FROM audit_event a LEFT JOIN app_user u ON u.id = a.actor_id"
                + "   WHERE a.organization_id = ? AND a.occurred_at BETWEEN ? AND ?"
                + " UNION ALL"
                + " SELECT s.id::text, 'SEGURANCA', s.occurred_at, s.user_id, u.name, u.email, s.type, 'SEGURANCA', 'usuario', NULL,"
                + "   NULL, NULL, NULL, NULL, s.ip, NULL, NULL, NULL FROM security_event s LEFT JOIN app_user u ON u.id = s.user_id"
                + "   WHERE s.organization_id = ? AND s.occurred_at BETWEEN ? AND ?) q ORDER BY quando DESC LIMIT ?",
                (rs, i) -> new Linha(rs.getString(1), rs.getString(2), rs.getTimestamp(3).toInstant(), rs.getObject(4, UUID.class),
                        rs.getString(5), rs.getString(6), null, rs.getString(7), rs.getString(8), rs.getString(9), rs.getString(10),
                        rs.getString(11), rs.getString(12), rs.getString(13), (Integer) rs.getObject(14), rs.getString(15),
                        rs.getString(16), (Integer) rs.getObject(17), rs.getString(18)),
                org, d, a, org, d, a, limite);
    }

    @Override
    public List<Usuario> usuarios(UUID org) {
        return jdbc.query("SELECT u.id, u.name, u.email FROM app_user u JOIN organization_membership m ON m.user_id = u.id"
                + " WHERE m.organization_id = ? ORDER BY u.name", (rs, i) -> new Usuario(rs.getObject(1, UUID.class),
                        rs.getString(2), rs.getString(3)), org);
    }
}
