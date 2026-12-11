package com.eip.modules.bi.adapter.out.persistence;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import com.eip.modules.bi.domain.port.out.MeusDashboardsPort;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

/** Adapter JDBC de Meus Dashboards. Consultas fixas com parametros, na transacao do chamador (RLS FORCE). */
@Repository
class MeusDashboardsJdbcAdapter implements MeusDashboardsPort {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final TypeReference<Map<String, String>> MAPA = new TypeReference<>() {
    };
    private static final String SELECT = "SELECT d.id, d.user_id, u.name AS dono, d.name, d.description, d.colunas,"
            + " d.compartilhado, d.permissao_compartilhamento, d.compartilhado_em, d.is_default, d.version, d.created_at, d.updated_at FROM dashboard d"
            + " LEFT JOIN app_user u ON u.id = d.user_id WHERE d.organization_id = ?";

    private final JdbcTemplate jdbc;

    MeusDashboardsJdbcAdapter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<DashboardLinha> listar(UUID org, UUID usuario) {
        List<DashboardLinha> base = jdbc.query(SELECT + " AND (d.user_id = ? OR d.user_id IS NULL OR d.compartilhado)"
                + " ORDER BY d.updated_at DESC, d.id", (rs, i) -> linha(rs, List.of()), org, usuario);
        if (base.isEmpty()) {
            return base;
        }
        Map<UUID, List<WidgetLinha>> ws = widgets(org, null);
        return base.stream().map(d -> comWidgets(d, ws.getOrDefault(d.id(), List.of()))).toList();
    }

    @Override
    public Optional<DashboardLinha> porId(UUID org, UUID id) {
        return jdbc.query(SELECT + " AND d.id = ?", (rs, i) -> linha(rs, List.of()), org, id).stream().findFirst()
                .map(d -> comWidgets(d, widgets(org, id).getOrDefault(id, List.of())));
    }

    @Override
    public void inserir(UUID org, UUID usuario, UUID id, Gravacao g) {
        jdbc.update("INSERT INTO dashboard (id, organization_id, user_id, name, description, layout, is_default, colunas,"
                + " compartilhado, permissao_compartilhamento, compartilhado_em, version, created_at, updated_at)"
                + " VALUES (?, ?, ?, ?, ?, NULL, false, ?, ?, ?, CASE WHEN ? THEN now() END, 0, now(), now())",
                id, org, usuario, g.nome(), g.descricao(), g.colunas(), g.compartilhado(), g.permissao(),
                g.compartilhado());
        gravarWidgets(org, id, g.widgets());
    }

    @Override
    public boolean atualizar(UUID org, UUID id, Gravacao g, long versao) {
        int n = jdbc.update("UPDATE dashboard SET name = ?, description = ?, colunas = ?, compartilhado = ?,"
                + " permissao_compartilhamento = ?, compartilhado_em = CASE WHEN ? THEN COALESCE(compartilhado_em, now()) END,"
                + " version = version + 1, updated_at = now() WHERE organization_id = ? AND id = ? AND version = ?",
                g.nome(), g.descricao(), g.colunas(), g.compartilhado(), g.permissao(), g.compartilhado(), org, id,
                versao);
        if (n != 1) {
            return false;
        }
        jdbc.update("DELETE FROM dashboard_widget WHERE organization_id = ? AND dashboard_id = ?", org, id);
        gravarWidgets(org, id, g.widgets());
        return true;
    }

    @Override
    public boolean descompartilhar(UUID org, UUID id) {
        return jdbc.update("UPDATE dashboard SET compartilhado = false, compartilhado_em = NULL, version = version + 1,"
                + " updated_at = now() WHERE organization_id = ? AND id = ?", org, id) == 1;
    }

    @Override
    public boolean remover(UUID org, UUID id) {
        return jdbc.update("DELETE FROM dashboard WHERE organization_id = ? AND id = ?", org, id) == 1;
    }

    private void gravarWidgets(UUID org, UUID dashboardId, List<WidgetLinha> widgets) {
        for (WidgetLinha w : widgets) {
            jdbc.update("INSERT INTO dashboard_widget (id, organization_id, dashboard_id, tipo, titulo, config, ordem,"
                    + " metric_code, posicao, largura, parametros, created_at)"
                    + " VALUES (?, ?, ?, ?, ?, NULL, ?, ?, ?, ?, ?::jsonb, now())",
                    w.id(), org, dashboardId, w.tipo(), w.titulo(), w.posicao(), w.metricCode(), w.posicao(),
                    w.largura(), json(w.parametros()));
        }
    }

    private Map<UUID, List<WidgetLinha>> widgets(UUID org, UUID dashboardId) {
        Map<UUID, List<WidgetLinha>> out = new HashMap<>();
        jdbc.query("SELECT dashboard_id, id, tipo, titulo, metric_code, COALESCE(posicao, ordem, 0) AS pos, largura,"
                + " parametros::text AS parametros FROM dashboard_widget WHERE organization_id = ?"
                + " AND (?::uuid IS NULL OR dashboard_id = ?::uuid) ORDER BY pos, id", rs -> {
                    out.computeIfAbsent(rs.getObject("dashboard_id", UUID.class), k -> new ArrayList<>())
                            .add(new WidgetLinha(rs.getObject("id", UUID.class), rs.getString("tipo"),
                                    rs.getString("titulo"), rs.getString("metric_code"), rs.getInt("pos"),
                                    rs.getInt("largura"), mapa(rs.getString("parametros"))));
                }, org, dashboardId, dashboardId);
        return out;
    }

    private static DashboardLinha comWidgets(DashboardLinha d, List<WidgetLinha> ws) {
        return new DashboardLinha(d.id(), d.userId(), d.donoNome(), d.nome(), d.descricao(), d.colunas(),
                d.compartilhado(), d.permissao(), d.compartilhadoEm(), d.padrao(), d.version(), d.criadoEm(), d.atualizadoEm(), List.copyOf(ws));
    }

    private static DashboardLinha linha(java.sql.ResultSet rs, List<WidgetLinha> ws) throws java.sql.SQLException {
        Timestamp c = rs.getTimestamp("created_at");
        Timestamp u = rs.getTimestamp("updated_at");
        Timestamp ce = rs.getTimestamp("compartilhado_em");
        return new DashboardLinha(rs.getObject("id", UUID.class), rs.getObject("user_id", UUID.class),
                rs.getString("dono"), rs.getString("name"), rs.getString("description"), rs.getInt("colunas"),
                rs.getBoolean("compartilhado"), rs.getString("permissao_compartilhamento"),
                ce == null ? null : ce.toInstant(), rs.getBoolean("is_default"), rs.getLong("version"),
                c == null ? Instant.EPOCH : c.toInstant(), u == null ? Instant.EPOCH : u.toInstant(), ws);
    }

    private static Map<String, String> mapa(String json) {
        if (json == null || json.isBlank()) {
            return Map.of();
        }
        try {
            return new LinkedHashMap<>(JSON.readValue(json, MAPA));
        } catch (Exception e) {
            return Map.of();
        }
    }

    private static String json(Map<String, String> m) {
        try {
            return JSON.writeValueAsString(m == null ? Map.of() : m);
        } catch (Exception e) {
            return "{}";
        }
    }
}
