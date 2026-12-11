package com.eip.modules.finance.adapter.out.persistence;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import com.eip.modules.finance.domain.port.out.TradeFinancePort;

/** JDBC de Trade Finance. Consultas parametrizadas, transacao do chamador (RLS FORCE) e filtro por organizacao. */
@Repository
class TradeFinanceJdbcAdapter implements TradeFinancePort {

    private static final String SELECT = "SELECT id, numero, tipo, status, banco, banco_avisador, banco_confirmador,"
            + " legal_entity_id, beneficiario, customer_id, ordenante, valor, moeda, data_emissao, data_vencimento, contrato_id,"
            + " contrato_numero, export_id, incoterm, porto_embarque, porto_descarga, embarque_parcial, transbordo,"
            + " documentos_exigidos::text AS docs, descricao, emendas, ultima_emenda, version, created_at"
            + " FROM trade_finance_instrumento WHERE organization_id = ?";

    private final JdbcTemplate jdbc;

    TradeFinanceJdbcAdapter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static Instrumento map(ResultSet rs) throws SQLException {
        return new Instrumento(rs.getObject("id", UUID.class), rs.getString("numero"), rs.getString("tipo"), rs.getString("status"),
                rs.getString("banco"), rs.getString("banco_avisador"), rs.getString("banco_confirmador"),
                rs.getObject("legal_entity_id", UUID.class), rs.getString("beneficiario"), rs.getObject("customer_id", UUID.class),
                rs.getString("ordenante"), rs.getBigDecimal("valor"), rs.getString("moeda"),
                rs.getObject("data_emissao", LocalDate.class), rs.getObject("data_vencimento", LocalDate.class),
                rs.getObject("contrato_id", UUID.class), rs.getString("contrato_numero"), rs.getObject("export_id", UUID.class),
                rs.getString("incoterm"), rs.getString("porto_embarque"), rs.getString("porto_descarga"),
                rs.getBoolean("embarque_parcial"), rs.getBoolean("transbordo"), rs.getString("docs"), rs.getString("descricao"),
                rs.getInt("emendas"), rs.getObject("ultima_emenda", LocalDate.class), rs.getLong("version"),
                rs.getObject("created_at", OffsetDateTime.class));
    }

    @Override
    public List<Instrumento> listar(UUID org) {
        return jdbc.query(SELECT + " ORDER BY data_vencimento", (rs, n) -> map(rs), org);
    }

    @Override
    public Optional<Instrumento> porId(UUID org, UUID id) {
        return jdbc.query(SELECT + " AND id = ?", (rs, n) -> map(rs), org, id).stream().findFirst();
    }

    @Override
    public boolean numeroEmUso(UUID org, String numero, UUID ignorar) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM trade_finance_instrumento WHERE organization_id = ?"
                + " AND lower(numero) = lower(?) AND (?::uuid IS NULL OR id <> ?::uuid)", Integer.class, org, numero, ignorar, ignorar);
        return n != null && n > 0;
    }

    @Override
    public void inserir(UUID org, Instrumento i, UUID usuario) {
        jdbc.update("INSERT INTO trade_finance_instrumento (id, organization_id, numero, tipo, status, banco, banco_avisador,"
                + " banco_confirmador, legal_entity_id, beneficiario, customer_id, ordenante, valor, moeda, data_emissao,"
                + " data_vencimento, contrato_id, contrato_numero, export_id, incoterm, porto_embarque, porto_descarga,"
                + " embarque_parcial, transbordo, documentos_exigidos, descricao, created_by)"
                + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?, ?)",
                i.id(), org, i.numero(), i.tipo(), i.status(), i.banco(), i.bancoAvisador(), i.bancoConfirmador(), i.legalEntityId(),
                i.beneficiario(), i.customerId(), i.ordenante(), i.valor(), i.moeda(), i.emissao(), i.vencimento(), i.contratoId(),
                i.contratoNumero(), i.exportId(), i.incoterm(), i.portoEmbarque(), i.portoDescarga(), i.embarqueParcial(),
                i.transbordo(), i.documentosJson(), i.descricao(), usuario);
    }

    @Override
    public int atualizar(UUID org, Instrumento i) {
        return jdbc.update("UPDATE trade_finance_instrumento SET numero = ?, tipo = ?, status = ?, banco = ?, banco_avisador = ?,"
                + " banco_confirmador = ?, legal_entity_id = ?, beneficiario = ?, customer_id = ?, ordenante = ?, valor = ?, moeda = ?,"
                + " data_emissao = ?, data_vencimento = ?, contrato_id = ?, contrato_numero = ?, export_id = ?, incoterm = ?,"
                + " porto_embarque = ?, porto_descarga = ?, embarque_parcial = ?, transbordo = ?, documentos_exigidos = ?::jsonb,"
                + " descricao = ?, emendas = ?, ultima_emenda = ?, version = version + 1, updated_at = now()"
                + " WHERE organization_id = ? AND id = ? AND version = ?",
                i.numero(), i.tipo(), i.status(), i.banco(), i.bancoAvisador(), i.bancoConfirmador(), i.legalEntityId(),
                i.beneficiario(), i.customerId(), i.ordenante(), i.valor(), i.moeda(), i.emissao(), i.vencimento(), i.contratoId(),
                i.contratoNumero(), i.exportId(), i.incoterm(), i.portoEmbarque(), i.portoDescarga(), i.embarqueParcial(),
                i.transbordo(), i.documentosJson(), i.descricao(), i.emendas(), i.ultimaEmenda(), org, i.id(), i.versao());
    }

    @Override
    public void excluir(UUID org, UUID id) {
        jdbc.update("DELETE FROM trade_finance_instrumento WHERE organization_id = ? AND id = ?", org, id);
    }

    @Override
    public void registrarEvento(UUID org, UUID instrumentoId, String evento, String detalhes, UUID usuario) {
        jdbc.update("INSERT INTO trade_finance_evento (id, organization_id, instrumento_id, evento, detalhes, usuario_id, usuario_nome)"
                + " VALUES (?, ?, ?, ?, ?, ?, (SELECT name FROM app_user WHERE id = ?))",
                UUID.randomUUID(), org, instrumentoId, evento, detalhes, usuario, usuario);
    }

    @Override
    public List<Evento> eventos(UUID org, UUID instrumentoId) {
        return jdbc.query("SELECT id, instrumento_id, evento, detalhes, usuario_nome, created_at FROM trade_finance_evento"
                + " WHERE organization_id = ? AND instrumento_id = ? ORDER BY created_at",
                (rs, n) -> new Evento(rs.getObject("id", UUID.class), rs.getObject("instrumento_id", UUID.class),
                        rs.getString("evento"), rs.getString("detalhes"), rs.getString("usuario_nome"),
                        rs.getObject("created_at", OffsetDateTime.class)), org, instrumentoId);
    }

    @Override
    public List<Ref> empresas(UUID org) {
        return jdbc.query("SELECT id, COALESCE(NULLIF(nome_fantasia, ''), razao_social) AS nome, cnpj FROM legal_entity"
                + " WHERE organization_id = ? ORDER BY 2", (rs, n) -> new Ref(rs.getObject(1, UUID.class), rs.getString(2),
                        rs.getString(3)), org);
    }

    @Override
    public List<Ref> clientes(UUID org) {
        return jdbc.query("SELECT id, name, country FROM customer WHERE organization_id = ? ORDER BY name LIMIT 2000",
                (rs, n) -> new Ref(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3)), org);
    }

    @Override
    public List<Ref> contratos(UUID org) {
        return jdbc.query("SELECT id, numero, importador_nome FROM contrato WHERE organization_id = ? AND status IN ('DRAFT','ACTIVE')"
                + " ORDER BY created_at DESC LIMIT 1000", (rs, n) -> new Ref(rs.getObject(1, UUID.class), rs.getString(2),
                        rs.getString(3)), org);
    }

    @Override
    public List<String> bancosUsados(UUID org) {
        return jdbc.queryForList("SELECT DISTINCT b FROM (SELECT banco AS b FROM trade_finance_instrumento WHERE organization_id = ?"
                + " UNION SELECT banco_avisador FROM trade_finance_instrumento WHERE organization_id = ?"
                + " UNION SELECT banco_confirmador FROM trade_finance_instrumento WHERE organization_id = ?) x"
                + " WHERE b IS NOT NULL AND b <> '' ORDER BY b", String.class, org, org, org);
    }
}
