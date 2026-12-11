package com.eip.modules.construtor.adapter.out;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import com.eip.modules.construtor.domain.DefinicaoTela.FonteReferencia;
import com.eip.modules.construtor.domain.TelasPort;

/**
 * Adapter JDBC das telas geradas (V93) e leitura somente consulta dos cadastros do EIP usados como combo (pais,
 * cliente, produto, exportacao, transportadora). Consultas fixas com parametros; o nome da fonte nunca vira SQL.
 */
@Repository
class TelasJdbcAdapter implements TelasPort {

    private static final String SELECT = "SELECT t.id, t.nome, t.descricao, t.icone, t.definicao::text AS definicao,"
            + " t.status, t.origem, t.version, u.name AS criado_por, t.created_at, t.updated_at,"
            + " (SELECT count(*) FROM tela_gerada_registro r WHERE r.tela_id = t.id) AS total"
            + " FROM tela_gerada t LEFT JOIN app_user u ON u.id = t.created_by WHERE t.organization_id = ?";
    private static final String SELECT_REG = "SELECT r.id, r.tela_id, r.dados::text AS dados, r.version,"
            + " u.name AS criado_por, r.created_at, r.updated_at FROM tela_gerada_registro r"
            + " LEFT JOIN app_user u ON u.id = r.created_by WHERE r.organization_id = ? AND r.tela_id = ?";
    private static final String FILTRO_BUSCA = " AND (?::text IS NULL OR r.dados::text ILIKE '%' || ? || '%')";
    private static final int MAX_OPCOES = 500;

    private final JdbcTemplate jdbc;

    TelasJdbcAdapter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<Tela> listar(UUID org) {
        return jdbc.query(SELECT + " ORDER BY t.updated_at DESC, t.id", (rs, i) -> tela(rs), org);
    }

    @Override
    public Optional<Tela> porId(UUID org, UUID id) {
        return jdbc.query(SELECT + " AND t.id = ?", (rs, i) -> tela(rs), org, id).stream().findFirst();
    }

    @Override
    public boolean nomeExiste(UUID org, String nome, UUID excetoId) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM tela_gerada WHERE organization_id = ?"
                + " AND lower(btrim(nome)) = lower(btrim(?)) AND (?::uuid IS NULL OR id <> ?::uuid)", Integer.class,
                org, nome, excetoId, excetoId);
        return n != null && n > 0;
    }

    @Override
    public void inserir(UUID org, UUID id, String nome, String descricao, String icone, String definicaoJson,
            String status, String origem, UUID usuario) {
        jdbc.update("INSERT INTO tela_gerada (id, organization_id, nome, descricao, icone, definicao, status, origem,"
                + " version, created_by, created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?::jsonb, ?, ?, 0, ?, now(), now())",
                id, org, nome, descricao, icone, definicaoJson, status, origem, usuario);
    }

    @Override
    public boolean atualizar(UUID org, UUID id, String nome, String descricao, String icone, String definicaoJson,
            String status, long versao) {
        return jdbc.update("UPDATE tela_gerada SET nome = ?, descricao = ?, icone = ?, definicao = ?::jsonb, status = ?,"
                + " version = version + 1, updated_at = now() WHERE organization_id = ? AND id = ? AND version = ?",
                nome, descricao, icone, definicaoJson, status, org, id, versao) == 1;
    }

    @Override
    public boolean remover(UUID org, UUID id) {
        return jdbc.update("DELETE FROM tela_gerada WHERE organization_id = ? AND id = ?", org, id) == 1;
    }

    @Override
    public List<Registro> registros(UUID org, UUID telaId, String busca, int offset, int limite) {
        return jdbc.query(SELECT_REG + FILTRO_BUSCA + " ORDER BY r.created_at DESC, r.id OFFSET ? LIMIT ?",
                (rs, i) -> registro(rs), org, telaId, busca, busca, offset, limite);
    }

    @Override
    public long contarRegistros(UUID org, UUID telaId, String busca) {
        Long n = jdbc.queryForObject("SELECT count(*) FROM tela_gerada_registro r WHERE r.organization_id = ?"
                + " AND r.tela_id = ?" + FILTRO_BUSCA, Long.class, org, telaId, busca, busca);
        return n == null ? 0 : n;
    }

    @Override
    public Optional<Registro> registro(UUID org, UUID telaId, UUID id) {
        return jdbc.query(SELECT_REG + " AND r.id = ?", (rs, i) -> registro(rs), org, telaId, id).stream().findFirst();
    }

    @Override
    public void inserirRegistro(UUID org, UUID telaId, UUID id, String dadosJson, UUID usuario) {
        jdbc.update("INSERT INTO tela_gerada_registro (id, organization_id, tela_id, dados, version, created_by,"
                + " updated_by, created_at, updated_at) VALUES (?, ?, ?, ?::jsonb, 0, ?, ?, now(), now())",
                id, org, telaId, dadosJson, usuario, usuario);
    }

    @Override
    public boolean atualizarRegistro(UUID org, UUID telaId, UUID id, String dadosJson, UUID usuario, long versao) {
        return jdbc.update("UPDATE tela_gerada_registro SET dados = ?::jsonb, updated_by = ?, version = version + 1,"
                + " updated_at = now() WHERE organization_id = ? AND tela_id = ? AND id = ? AND version = ?",
                dadosJson, usuario, org, telaId, id, versao) == 1;
    }

    @Override
    public boolean removerRegistro(UUID org, UUID telaId, UUID id) {
        return jdbc.update("DELETE FROM tela_gerada_registro WHERE organization_id = ? AND tela_id = ? AND id = ?",
                org, telaId, id) == 1;
    }

    @Override
    public List<Opcao> opcoes(UUID org, FonteReferencia fonte, String busca) {
        String q = busca == null || busca.isBlank() ? null : busca.trim();
        return switch (fonte) {
            case PAIS -> jdbc.query("SELECT alpha2, name_pt, alpha2 FROM country WHERE (?::text IS NULL"
                    + " OR name_pt ILIKE '%' || ? || '%' OR alpha2 ILIKE ?) ORDER BY name_pt LIMIT " + MAX_OPCOES,
                    (rs, i) -> opcao(rs), q, q, q);
            case CLIENTE -> jdbc.query("SELECT id::text, name, document FROM customer WHERE organization_id = ?"
                    + " AND (?::text IS NULL OR name ILIKE '%' || ? || '%') ORDER BY name LIMIT " + MAX_OPCOES,
                    (rs, i) -> opcao(rs), org, q, q);
            case PRODUTO -> jdbc.query("SELECT id::text, COALESCE(NULLIF(name, ''), description), ncm FROM product"
                    + " WHERE organization_id = ? AND (?::text IS NULL OR description ILIKE '%' || ? || '%'"
                    + " OR name ILIKE '%' || ? || '%') ORDER BY 2 LIMIT " + MAX_OPCOES, (rs, i) -> opcao(rs), org, q, q, q);
            case EXPORTACAO -> jdbc.query("SELECT e.id::text, COALESCE(e.reference, e.id::text), c.name FROM export e"
                    + " LEFT JOIN customer c ON c.id = e.customer_id AND c.organization_id = e.organization_id"
                    + " WHERE e.organization_id = ? AND (?::text IS NULL OR e.reference ILIKE '%' || ? || '%')"
                    + " ORDER BY e.created_at DESC LIMIT " + MAX_OPCOES, (rs, i) -> opcao(rs), org, q, q);
            case TRANSPORTADORA -> jdbc.query("SELECT id::text, name, cnpj FROM transportadora WHERE organization_id = ?"
                    + " AND (?::text IS NULL OR name ILIKE '%' || ? || '%') ORDER BY name LIMIT " + MAX_OPCOES,
                    (rs, i) -> opcao(rs), org, q, q);
            default -> List.of();
        };
    }

    @Override
    public boolean existe(UUID org, FonteReferencia fonte, String valor) {
        String sql = switch (fonte) {
            case PAIS -> "SELECT count(*) FROM country WHERE alpha2 = upper(?) AND ?::uuid IS NULL";
            case CLIENTE -> "SELECT count(*) FROM customer WHERE id::text = ? AND organization_id = ?";
            case PRODUTO -> "SELECT count(*) FROM product WHERE id::text = ? AND organization_id = ?";
            case EXPORTACAO -> "SELECT count(*) FROM export WHERE id::text = ? AND organization_id = ?";
            case TRANSPORTADORA -> "SELECT count(*) FROM transportadora WHERE id::text = ? AND organization_id = ?";
            default -> null;
        };
        if (sql == null) {
            return true;
        }
        Integer n = jdbc.queryForObject(sql, Integer.class, valor, fonte == FonteReferencia.PAIS ? null : org);
        return n != null && n > 0;
    }

    private static Opcao opcao(ResultSet rs) throws SQLException {
        return new Opcao(rs.getString(1), rs.getString(2), rs.getString(3));
    }

    private static Tela tela(ResultSet rs) throws SQLException {
        return new Tela(rs.getObject("id", UUID.class), rs.getString("nome"), rs.getString("descricao"),
                rs.getString("icone"), rs.getString("definicao"), rs.getString("status"), rs.getString("origem"),
                rs.getLong("version"), rs.getString("criado_por"), rs.getTimestamp("created_at").toInstant(),
                rs.getTimestamp("updated_at").toInstant(), rs.getLong("total"));
    }

    private static Registro registro(ResultSet rs) throws SQLException {
        return new Registro(rs.getObject("id", UUID.class), rs.getObject("tela_id", UUID.class), rs.getString("dados"),
                rs.getLong("version"), rs.getString("criado_por"), rs.getTimestamp("created_at").toInstant(),
                rs.getTimestamp("updated_at").toInstant());
    }
}
