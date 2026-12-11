package com.eip.modules.crm.adapter.out.persistence;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import com.eip.modules.crm.domain.port.out.OportunidadePipelinePort;

/**
 * Pipeline via JDBC (RLS FORCE + filtro {@code organization_id}). Oportunidades antigas podem apontar para
 * {@code crm_cliente}; o nome do cliente cai para esse cadastro quando nao ha {@code customer}.
 */
@Repository
class OportunidadePipelineJdbcAdapter implements OportunidadePipelinePort {

    private static final String SELECT = "SELECT o.id, o.titulo, o.cliente_id, COALESCE(c.name, k.name) AS cliente_nome,"
            + " o.valor_estimado, COALESCE(o.moeda, 'USD') AS moeda, o.probabilidade, o.estagio, o.fechamento_previsto,"
            + " o.responsavel_id, u.name AS responsavel_nome, o.produto_id, COALESCE(p.name, p.description) AS produto_nome,"
            + " o.descricao, o.motivo_perda, o.version, o.created_at, o.updated_at FROM oportunidade o"
            + " LEFT JOIN customer c ON c.id = o.cliente_id AND c.organization_id = o.organization_id"
            + " LEFT JOIN crm_cliente k ON k.id = o.cliente_id AND k.organization_id = o.organization_id"
            + " LEFT JOIN app_user u ON u.id = o.responsavel_id"
            + " LEFT JOIN product p ON p.id = o.produto_id AND p.organization_id = o.organization_id"
            + " WHERE o.organization_id = ?";

    private final JdbcTemplate jdbc;

    OportunidadePipelineJdbcAdapter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<Linha> listar(UUID org) {
        return jdbc.query(SELECT + " ORDER BY o.fechamento_previsto NULLS LAST, o.created_at DESC", (rs, i) -> linha(rs), org);
    }

    @Override
    public Optional<Linha> porId(UUID org, UUID id) {
        return jdbc.query(SELECT + " AND o.id = ?", (rs, i) -> linha(rs), org, id).stream().findFirst();
    }

    @Override
    public List<Opcao> clientes(UUID org) {
        return jdbc.query("SELECT id, name, document FROM customer WHERE organization_id = ? AND COALESCE(status, 'ATIVO') <> 'INATIVO'"
                + " ORDER BY name", (rs, i) -> opcao(rs), org);
    }

    @Override
    public List<Opcao> usuarios(UUID org) {
        return jdbc.query("SELECT u.id, u.name, u.email FROM app_user u JOIN organization_membership m ON m.user_id = u.id"
                + " WHERE m.organization_id = ? AND m.status = 'ACTIVE' ORDER BY u.name", (rs, i) -> opcao(rs), org);
    }

    @Override
    public List<Opcao> produtos(UUID org) {
        return jdbc.query("SELECT id, COALESCE(name, description), ncm FROM product WHERE organization_id = ?"
                + " ORDER BY COALESCE(name, description)", (rs, i) -> opcao(rs), org);
    }

    @Override
    public boolean clienteExiste(UUID org, UUID id) {
        return existe("SELECT count(*) FROM customer WHERE organization_id = ? AND id = ?", org, id);
    }

    @Override
    public boolean usuarioDoTenant(UUID org, UUID usuario) {
        return existe("SELECT count(*) FROM organization_membership WHERE organization_id = ? AND user_id = ?"
                + " AND status = 'ACTIVE'", org, usuario);
    }

    @Override
    public boolean produtoExiste(UUID org, UUID id) {
        return existe("SELECT count(*) FROM product WHERE organization_id = ? AND id = ?", org, id);
    }

    @Override
    public void inserir(UUID org, UUID id, Gravacao g, UUID usuario) {
        jdbc.update("INSERT INTO oportunidade (id, organization_id, cliente_id, titulo, valor_estimado, moeda, estagio,"
                + " probabilidade, fechamento_previsto, responsavel_id, produto_id, descricao, motivo_perda, created_by,"
                + " version, created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 0, now(), now())",
                id, org, g.clienteId(), g.titulo(), g.valor(), g.moeda(), g.estagio(), g.probabilidade(),
                g.fechamentoPrevisto(), g.responsavelId(), g.produtoId(), g.descricao(), g.motivoPerda(), usuario);
    }

    @Override
    public boolean atualizar(UUID org, UUID id, Gravacao g, long versao) {
        return jdbc.update("UPDATE oportunidade SET cliente_id = ?, titulo = ?, valor_estimado = ?, moeda = ?, estagio = ?,"
                + " probabilidade = ?, fechamento_previsto = ?, responsavel_id = ?, produto_id = ?, descricao = ?,"
                + " motivo_perda = ?, version = version + 1, updated_at = now()"
                + " WHERE organization_id = ? AND id = ? AND version = ?", g.clienteId(), g.titulo(), g.valor(), g.moeda(),
                g.estagio(), g.probabilidade(), g.fechamentoPrevisto(), g.responsavelId(), g.produtoId(), g.descricao(),
                g.motivoPerda(), org, id, versao) == 1;
    }

    @Override
    public boolean remover(UUID org, UUID id) {
        return jdbc.update("DELETE FROM oportunidade WHERE organization_id = ? AND id = ?", org, id) == 1;
    }

    private boolean existe(String sql, UUID org, UUID id) {
        Integer n = jdbc.queryForObject(sql, Integer.class, org, id);
        return n != null && n > 0;
    }

    private static Opcao opcao(ResultSet rs) throws SQLException {
        return new Opcao(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3));
    }

    private static Linha linha(ResultSet rs) throws SQLException {
        return new Linha(rs.getObject("id", UUID.class), rs.getString("titulo"), rs.getObject("cliente_id", UUID.class),
                rs.getString("cliente_nome"), rs.getBigDecimal("valor_estimado"), rs.getString("moeda"),
                (Integer) rs.getObject("probabilidade"), rs.getString("estagio"),
                rs.getObject("fechamento_previsto", LocalDate.class), rs.getObject("responsavel_id", UUID.class),
                rs.getString("responsavel_nome"), rs.getObject("produto_id", UUID.class), rs.getString("produto_nome"),
                rs.getString("descricao"), rs.getString("motivo_perda"), rs.getLong("version"), ts(rs, "created_at"),
                ts(rs, "updated_at"));
    }

    private static Instant ts(ResultSet rs, String c) throws SQLException {
        Timestamp t = rs.getTimestamp(c);
        return t == null ? null : t.toInstant();
    }
}
