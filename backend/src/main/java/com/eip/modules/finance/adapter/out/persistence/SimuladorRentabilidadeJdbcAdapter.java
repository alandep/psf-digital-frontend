package com.eip.modules.finance.adapter.out.persistence;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import com.eip.modules.finance.domain.port.out.SimuladorRentabilidadePort;

/** JDBC de simulacoes/cenarios. Consultas parametrizadas, transacao do chamador (RLS FORCE) e filtro por organizacao. */
@Repository
class SimuladorRentabilidadeJdbcAdapter implements SimuladorRentabilidadePort {

    private static final String CENARIO = "SELECT id, nome, tipo, descricao, product_id, produto, pais_destino, volume,"
            + " preco_unitario, moeda, cambio, frete, custo_produto, outros_custos, receita, custo_total, margem, margem_pct,"
            + " risco, version, created_by_nome, created_at FROM rentabilidade_cenario WHERE organization_id = ?";

    private final JdbcTemplate jdbc;

    SimuladorRentabilidadeJdbcAdapter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<Historico> historico(UUID org) {
        return jdbc.query("SELECT i.product_id, e.destination_country, e.currency, e.total_amount, e.total_cost,"
                + " b.freight_cost, b.insurance_cost, b.port_charges, b.currency AS moeda_embarque"
                + " FROM export e"
                + " JOIN LATERAL (SELECT product_id FROM export_item x WHERE x.export_id = e.id AND x.organization_id = e.organization_id"
                + "   ORDER BY x.id LIMIT 1) i ON true"
                + " LEFT JOIN LATERAL (SELECT freight_cost, insurance_cost, port_charges, currency FROM embarque y"
                + "   WHERE y.export_id = e.id AND y.organization_id = e.organization_id AND y.status <> 'CANCELADO'"
                + "   ORDER BY y.created_at DESC LIMIT 1) b ON true"
                + " WHERE e.organization_id = ? AND e.status <> 'CANCELADA' AND e.total_amount > 0"
                + " ORDER BY e.created_at DESC LIMIT 2000",
                (rs, n) -> new Historico(rs.getObject("product_id", UUID.class), rs.getString("destination_country"),
                        rs.getString("currency"), rs.getBigDecimal("total_amount"), rs.getBigDecimal("total_cost"),
                        rs.getBigDecimal("freight_cost"), rs.getBigDecimal("insurance_cost"), rs.getBigDecimal("port_charges"),
                        rs.getString("moeda_embarque")), org);
    }

    @Override
    public Optional<Produto> produto(UUID org, UUID id) {
        return jdbc.query("SELECT id, COALESCE(name, description) AS nome, ncm,"
                + " CASE WHEN (dados->>'export_tax') ~ '^[0-9]+(\\.[0-9]+)?$' THEN (dados->>'export_tax')::numeric END AS imposto"
                + " FROM product WHERE organization_id = ? AND id = ? AND deleted_at IS NULL",
                (rs, n) -> new Produto(rs.getObject("id", UUID.class), rs.getString("nome"), rs.getString("ncm"),
                        rs.getBigDecimal("imposto")), org, id).stream().findFirst();
    }

    @Override
    public void salvarSimulacao(UUID org, Simulacao s, UUID usuario) {
        jdbc.update("INSERT INTO rentabilidade_simulacao (id, organization_id, product_id, produto, pais_destino, volume, unidade,"
                + " moeda, cambio, receita_brl, custo_total_brl, margem_brl, margem_pct, entrada, resultado, created_by)"
                + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?::jsonb, ?)",
                s.id(), org, s.productId(), s.produto(), s.pais(), s.volume(), s.unidade(), s.moeda(), s.cambio(), s.receita(),
                s.custoTotal(), s.margem(), s.margemPct(), s.entradaJson(), s.resultadoJson(), usuario);
    }

    @Override
    public List<Simulacao> simulacoes(UUID org, int limite) {
        return jdbc.query("SELECT id, product_id, produto, pais_destino, volume, unidade, moeda, cambio, receita_brl,"
                + " custo_total_brl, margem_brl, margem_pct, entrada::text AS entrada, resultado::text AS resultado, created_at"
                + " FROM rentabilidade_simulacao WHERE organization_id = ? ORDER BY created_at DESC LIMIT ?",
                (rs, n) -> new Simulacao(rs.getObject("id", UUID.class), rs.getObject("product_id", UUID.class),
                        rs.getString("produto"), rs.getString("pais_destino"), rs.getBigDecimal("volume"), rs.getString("unidade"),
                        rs.getString("moeda"), rs.getBigDecimal("cambio"), rs.getBigDecimal("receita_brl"),
                        rs.getBigDecimal("custo_total_brl"), rs.getBigDecimal("margem_brl"), rs.getBigDecimal("margem_pct"),
                        rs.getString("entrada"), rs.getString("resultado"), rs.getObject("created_at", OffsetDateTime.class)),
                org, limite);
    }

    @Override
    public List<Cenario> cenarios(UUID org) {
        return jdbc.query(CENARIO + " ORDER BY created_at DESC LIMIT 2000", (rs, n) -> cenario(rs), org);
    }

    @Override
    public Optional<Cenario> cenario(UUID org, UUID id) {
        return jdbc.query(CENARIO + " AND id = ?", (rs, n) -> cenario(rs), org, id).stream().findFirst();
    }

    private static Cenario cenario(ResultSet rs) throws SQLException {
        return new Cenario(rs.getObject("id", UUID.class), rs.getString("nome"), rs.getString("tipo"), rs.getString("descricao"),
                rs.getObject("product_id", UUID.class), rs.getString("produto"), rs.getString("pais_destino"),
                rs.getBigDecimal("volume"), rs.getBigDecimal("preco_unitario"), rs.getString("moeda"), rs.getBigDecimal("cambio"),
                rs.getBigDecimal("frete"), rs.getBigDecimal("custo_produto"), rs.getBigDecimal("outros_custos"),
                rs.getBigDecimal("receita"), rs.getBigDecimal("custo_total"), rs.getBigDecimal("margem"),
                rs.getBigDecimal("margem_pct"), rs.getString("risco"), rs.getLong("version"), rs.getString("created_by_nome"),
                rs.getObject("created_at", OffsetDateTime.class));
    }

    @Override
    public void inserirCenario(UUID org, Cenario c, UUID usuario) {
        jdbc.update("INSERT INTO rentabilidade_cenario (id, organization_id, nome, tipo, descricao, product_id, produto,"
                + " pais_destino, volume, preco_unitario, moeda, cambio, frete, custo_produto, outros_custos, receita, custo_total,"
                + " margem, margem_pct, risco, created_by, created_by_nome) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?,"
                + " (SELECT name FROM app_user WHERE id = ?))",
                c.id(), org, c.nome(), c.tipo(), c.descricao(), c.productId(), c.produto(), c.pais(), c.volume(), c.preco(),
                c.moeda(), c.cambio(), c.frete(), c.custoProduto(), c.outros(), c.receita(), c.custoTotal(), c.margem(),
                c.margemPct(), c.risco(), usuario, usuario);
    }

    @Override
    public int atualizarCenario(UUID org, Cenario c) {
        return jdbc.update("UPDATE rentabilidade_cenario SET nome = ?, tipo = ?, descricao = ?, product_id = ?, produto = ?,"
                + " pais_destino = ?, volume = ?, preco_unitario = ?, moeda = ?, cambio = ?, frete = ?, custo_produto = ?,"
                + " outros_custos = ?, receita = ?, custo_total = ?, margem = ?, margem_pct = ?, risco = ?, version = version + 1,"
                + " updated_at = now() WHERE organization_id = ? AND id = ? AND version = ?",
                c.nome(), c.tipo(), c.descricao(), c.productId(), c.produto(), c.pais(), c.volume(), c.preco(), c.moeda(), c.cambio(),
                c.frete(), c.custoProduto(), c.outros(), c.receita(), c.custoTotal(), c.margem(), c.margemPct(), c.risco(), org,
                c.id(), c.versao());
    }

    @Override
    public void excluirCenario(UUID org, UUID id) {
        jdbc.update("DELETE FROM rentabilidade_cenario WHERE organization_id = ? AND id = ?", org, id);
    }
}
