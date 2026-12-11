package com.eip.modules.crm.adapter.out.persistence;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import com.eip.modules.crm.domain.port.out.ContatoPort;

/** Contatos via JDBC na transacao do chamador (RLS FORCE), sempre filtrando {@code organization_id}. */
@Repository
class ContatoJdbcAdapter implements ContatoPort {

    private static final String CONTATOS = "SELECT k.id, 'CONTATO' AS origem, k.customer_id, c.name AS cliente_nome,"
            + " upper(btrim(c.country)) AS cliente_pais, k.nome, k.email, k.telefone, k.cargo, k.departamento, k.principal,"
            + " k.status, k.observacoes, k.version, k.updated_at FROM cliente_contato k"
            + " JOIN customer c ON c.id = k.customer_id AND c.organization_id = k.organization_id WHERE k.organization_id = ?";

    /** Contato principal digitado no cadastro do cliente que ainda nao virou registro em cliente_contato. */
    private static final String PRINCIPAIS = "SELECT c.id, 'CLIENTE' AS origem, c.id AS customer_id, c.name AS cliente_nome,"
            + " upper(btrim(c.country)) AS cliente_pais, COALESCE(c.contato_nome, c.contact) AS nome, c.contato_email AS email,"
            + " c.contato_telefone AS telefone, NULL AS cargo, NULL AS departamento, true AS principal,"
            + " CASE WHEN c.status = 'INATIVO' THEN 'INATIVO' ELSE 'ATIVO' END AS status, NULL AS observacoes,"
            + " c.version, c.updated_at FROM customer c WHERE c.organization_id = ?"
            + " AND btrim(COALESCE(c.contato_nome, c.contact, '')) <> ''"
            + " AND NOT EXISTS (SELECT 1 FROM cliente_contato k WHERE k.organization_id = c.organization_id"
            + "   AND k.customer_id = c.id AND lower(btrim(k.nome)) = lower(btrim(COALESCE(c.contato_nome, c.contact))))";

    private final JdbcTemplate jdbc;

    ContatoJdbcAdapter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<Linha> listar(UUID org) {
        return jdbc.query("SELECT * FROM (" + CONTATOS + " UNION ALL " + PRINCIPAIS + ") q ORDER BY lower(nome), id",
                (rs, i) -> linha(rs), org, org);
    }

    @Override
    public Optional<Linha> porId(UUID org, UUID id) {
        return jdbc.query(CONTATOS + " AND k.id = ?", (rs, i) -> linha(rs), org, id).stream().findFirst();
    }

    @Override
    public Optional<ClienteRef> cliente(UUID org, UUID clienteId) {
        return jdbc.query("SELECT id, name, document, upper(btrim(country)) FROM customer WHERE organization_id = ? AND id = ?",
                (rs, i) -> ref(rs), org, clienteId).stream().findFirst();
    }

    @Override
    public List<ClienteRef> clientes(UUID org) {
        return jdbc.query("SELECT id, name, document, upper(btrim(country)) FROM customer WHERE organization_id = ?"
                + " ORDER BY name", (rs, i) -> ref(rs), org);
    }

    @Override
    public boolean emailExiste(UUID org, UUID clienteId, String email, UUID excetoId) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM cliente_contato WHERE organization_id = ? AND customer_id = ?"
                + " AND lower(email) = lower(?) AND (?::uuid IS NULL OR id <> ?::uuid)", Integer.class, org, clienteId, email,
                excetoId, excetoId);
        return n != null && n > 0;
    }

    @Override
    public void inserir(UUID org, UUID id, Gravacao g, UUID usuario) {
        jdbc.update("INSERT INTO cliente_contato (id, organization_id, customer_id, nome, email, telefone, cargo, departamento,"
                + " principal, status, observacoes, version, created_by, created_at, updated_at)"
                + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 0, ?, now(), now())", id, org, g.clienteId(), g.nome(), g.email(),
                g.telefone(), g.cargo(), g.departamento(), g.principal(), g.status(), g.observacoes(), usuario);
    }

    @Override
    public boolean atualizar(UUID org, UUID id, Gravacao g, long versao) {
        return jdbc.update("UPDATE cliente_contato SET customer_id = ?, nome = ?, email = ?, telefone = ?, cargo = ?,"
                + " departamento = ?, principal = ?, status = ?, observacoes = ?, version = version + 1, updated_at = now()"
                + " WHERE organization_id = ? AND id = ? AND version = ?", g.clienteId(), g.nome(), g.email(), g.telefone(),
                g.cargo(), g.departamento(), g.principal(), g.status(), g.observacoes(), org, id, versao) == 1;
    }

    @Override
    public void limparPrincipal(UUID org, UUID clienteId, UUID excetoId) {
        jdbc.update("UPDATE cliente_contato SET principal = false, updated_at = now() WHERE organization_id = ?"
                + " AND customer_id = ? AND id <> ? AND principal", org, clienteId, excetoId);
    }

    @Override
    public boolean remover(UUID org, UUID id) {
        return jdbc.update("DELETE FROM cliente_contato WHERE organization_id = ? AND id = ?", org, id) == 1;
    }

    private static Linha linha(ResultSet rs) throws SQLException {
        Timestamp t = rs.getTimestamp("updated_at");
        return new Linha(rs.getObject("id", UUID.class), rs.getString("origem"), rs.getObject("customer_id", UUID.class),
                rs.getString("cliente_nome"), rs.getString("cliente_pais"), rs.getString("nome"), rs.getString("email"),
                rs.getString("telefone"), rs.getString("cargo"), rs.getString("departamento"), rs.getBoolean("principal"),
                rs.getString("status"), rs.getString("observacoes"), rs.getLong("version"), t == null ? null : t.toInstant());
    }

    private static ClienteRef ref(ResultSet rs) throws SQLException {
        return new ClienteRef(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4));
    }
}
