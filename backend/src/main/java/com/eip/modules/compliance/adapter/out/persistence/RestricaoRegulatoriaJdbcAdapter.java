package com.eip.modules.compliance.adapter.out.persistence;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import com.eip.modules.compliance.domain.port.out.RestricaoRegulatoriaPort;

/**
 * Adapter JDBC de {@code restricao_regulatoria} (V71). Consultas fixas com parametros; executa na transacao do
 * chamador (RLS FORCE) e filtra {@code organization_id} explicitamente.
 */
@Repository
class RestricaoRegulatoriaJdbcAdapter implements RestricaoRegulatoriaPort {

    private static final String SELECT = "SELECT r.id, r.pais_codigo, c.name_pt AS pais_nome, r.product_id,"
            + " COALESCE(NULLIF(p.name, ''), p.description) AS produto_nome, r.tipo, r.severidade, r.descricao,"
            + " r.data_inicio, r.data_fim, r.fonte, r.fonte_url, r.version FROM restricao_regulatoria r"
            + " LEFT JOIN country c ON c.alpha2 = upper(btrim(r.pais_codigo))"
            + " LEFT JOIN product p ON p.id = r.product_id AND p.organization_id = r.organization_id"
            + " WHERE r.organization_id = ?";

    private final JdbcTemplate jdbc;

    RestricaoRegulatoriaJdbcAdapter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<Restricao> listar(UUID org) {
        return jdbc.query(SELECT + " ORDER BY r.data_inicio DESC, r.id", (rs, i) -> mapear(rs), org);
    }

    @Override
    public Optional<Restricao> porId(UUID org, UUID id) {
        return jdbc.query(SELECT + " AND r.id = ?", (rs, i) -> mapear(rs), org, id).stream().findFirst();
    }

    @Override
    public void inserir(UUID org, UUID id, Nova n, UUID usuario) {
        jdbc.update("INSERT INTO restricao_regulatoria (id, organization_id, pais_codigo, product_id, tipo,"
                + " severidade, descricao, data_inicio, data_fim, fonte, fonte_url, version, created_at, created_by)"
                + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 0, now(), ?)",
                id, org, n.paisCodigo(), n.productId(), n.tipo(), n.severidade(), n.descricao(), n.inicio(),
                n.fim(), n.fonte(), n.fonteUrl(), usuario);
    }

    @Override
    public boolean definirFim(UUID org, UUID id, LocalDate fim) {
        return jdbc.update("UPDATE restricao_regulatoria SET data_fim = ?, version = version + 1"
                + " WHERE organization_id = ? AND id = ?", fim, org, id) == 1;
    }

    @Override
    public Optional<String> snapshotDue(UUID org, UUID exportId) {
        return jdbc.query("SELECT siscomex_snapshot::text FROM due_declaration WHERE organization_id = ?"
                + " AND export_id = ? AND siscomex_snapshot IS NOT NULL ORDER BY updated_at DESC LIMIT 1",
                (rs, i) -> rs.getString(1), org, exportId).stream().findFirst();
    }

    @Override
    public Optional<String> numeroOficialDue(UUID org, UUID exportId) {
        return jdbc.query("SELECT numero_oficial FROM due_declaration WHERE organization_id = ? AND export_id = ?"
                + " AND numero_oficial IS NOT NULL AND btrim(numero_oficial) <> '' ORDER BY updated_at DESC LIMIT 1",
                (rs, i) -> rs.getString(1), org, exportId).stream().findFirst();
    }

    private static Restricao mapear(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new Restricao(rs.getObject("id", UUID.class), rs.getString("pais_codigo"), rs.getString("pais_nome"),
                rs.getObject("product_id", UUID.class), rs.getString("produto_nome"), rs.getString("tipo"),
                rs.getString("severidade"), rs.getString("descricao"), rs.getObject("data_inicio", LocalDate.class),
                rs.getObject("data_fim", LocalDate.class), rs.getString("fonte"), rs.getString("fonte_url"),
                rs.getLong("version"));
    }
}
