package com.eip.modules.cms.adapter.out.persistence;

import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import com.eip.modules.cms.domain.port.out.NotificacaoCentroPort;

/** Notificacoes via JDBC (RLS FORCE + filtro {@code organization_id}). */
@Repository
class NotificacaoCentroJdbcAdapter implements NotificacaoCentroPort {

    private static final String VISIVEL = " n.organization_id = ? AND (n.user_id IS NULL OR n.user_id = ?)";
    private static final String LIDA = "CASE WHEN n.user_id IS NOT NULL THEN n.read ELSE EXISTS (SELECT 1 FROM"
            + " app_notification_leitura l WHERE l.notification_id = n.id AND l.user_id = ?) END";

    private final JdbcTemplate jdbc;

    NotificacaoCentroJdbcAdapter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<Linha> listar(UUID org, UUID usuario, int limite) {
        return jdbc.query("SELECT n.id, n.type, n.title, n.body, COALESCE(n.prioridade, CASE n.type WHEN 'ERROR' THEN 'ALTA'"
                + " WHEN 'WARNING' THEN 'MEDIA' ELSE 'BAIXA' END) AS prioridade, COALESCE(n.categoria, 'SISTEMA') AS categoria,"
                + " COALESCE(n.canal, 'PLATAFORMA') AS canal, COALESCE(n.origem, 'Sistema') AS origem, n.link, " + LIDA
                + " AS lida, (n.user_id IS NOT NULL) AS do_usuario, n.created_at FROM app_notification n WHERE" + VISIVEL
                + " ORDER BY n.created_at DESC LIMIT ?",
                (rs, i) -> new Linha(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4),
                        rs.getString(5), rs.getString(6), rs.getString(7), rs.getString(8), rs.getString(9),
                        rs.getBoolean(10), rs.getBoolean(11), rs.getTimestamp(12).toInstant()),
                usuario, org, usuario, limite);
    }

    @Override
    public boolean marcar(UUID org, UUID usuario, UUID id, boolean lida) {
        List<Boolean> doUsuario = jdbc.query("SELECT n.user_id IS NOT NULL FROM app_notification n WHERE n.id = ? AND" + VISIVEL,
                (rs, i) -> rs.getBoolean(1), id, org, usuario);
        if (doUsuario.isEmpty()) {
            return false;
        }
        if (doUsuario.get(0)) {
            jdbc.update("UPDATE app_notification SET read = ? WHERE organization_id = ? AND id = ? AND user_id = ?", lida, org,
                    id, usuario);
        } else if (lida) {
            jdbc.update("INSERT INTO app_notification_leitura (notification_id, organization_id, user_id, lida_em)"
                    + " VALUES (?, ?, ?, now()) ON CONFLICT DO NOTHING", id, org, usuario);
        } else {
            jdbc.update("DELETE FROM app_notification_leitura WHERE organization_id = ? AND notification_id = ? AND user_id = ?",
                    org, id, usuario);
        }
        return true;
    }

    @Override
    public int marcarTodas(UUID org, UUID usuario) {
        int a = jdbc.update("UPDATE app_notification SET read = true WHERE organization_id = ? AND user_id = ? AND NOT read",
                org, usuario);
        int b = jdbc.update("INSERT INTO app_notification_leitura (notification_id, organization_id, user_id, lida_em)"
                + " SELECT n.id, n.organization_id, ?, now() FROM app_notification n WHERE n.organization_id = ?"
                + " AND n.user_id IS NULL ON CONFLICT DO NOTHING", usuario, org);
        return a + b;
    }

    @Override
    public long naoLidas(UUID org, UUID usuario) {
        Long n = jdbc.queryForObject("SELECT count(*) FROM app_notification n WHERE" + VISIVEL + " AND NOT (" + LIDA + ")",
                Long.class, org, usuario, usuario);
        return n == null ? 0 : n;
    }
}
