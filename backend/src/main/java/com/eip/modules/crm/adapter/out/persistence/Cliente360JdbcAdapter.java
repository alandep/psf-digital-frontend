package com.eip.modules.crm.adapter.out.persistence;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import com.eip.modules.crm.domain.port.out.Cliente360Port;

/**
 * Adapter JDBC da Visao 360. Consultas fixas com parametros, na transacao do chamador (RLS FORCE), filtrando
 * {@code organization_id}. Documento comparado so pelos digitos/letras (sem mascara) para ligar screening e CRM.
 */
@Repository
class Cliente360JdbcAdapter implements Cliente360Port {

    private static final String SELECT = "SELECT c.id, c.name, c.nome_fantasia, c.document,"
            + " COALESCE(p.alpha2, upper(btrim(c.country))) AS pais_codigo, COALESCE(p.name_pt, c.country) AS pais_nome,"
            + " c.cidade, c.address, c.segmento, COALESCE(c.contato_nome, c.contact) AS contato_nome, c.contato_email,"
            + " c.contato_telefone, c.website, c.observacoes, c.status, c.version, c.created_at, c.updated_at"
            + " FROM customer c LEFT JOIN country p ON p.alpha2 = upper(btrim(c.country))"
            + "   OR lower(p.name_pt) = lower(btrim(c.country)) OR lower(p.name_en) = lower(btrim(c.country))"
            + " WHERE c.organization_id = ?";
    private static final String DOC = "upper(regexp_replace(COALESCE(%s, ''), '[^A-Za-z0-9]', '', 'g'))";

    private final JdbcTemplate jdbc;

    Cliente360JdbcAdapter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<Linha> listar(UUID org) {
        return jdbc.query(SELECT + " ORDER BY c.name, c.id", (rs, i) -> linha(rs), org);
    }

    @Override
    public Optional<Linha> porId(UUID org, UUID id) {
        return jdbc.query(SELECT + " AND c.id = ?", (rs, i) -> linha(rs), org, id).stream().findFirst();
    }

    @Override
    public List<Agregado> agregados(UUID org, LocalDate hoje) {
        Map<UUID, Object[]> m = new HashMap<>();
        jdbc.query("SELECT customer_id, COALESCE(sum(total_amount) FILTER (WHERE currency = 'USD' AND status <> 'CANCELADA'), 0),"
                + " count(*) FILTER (WHERE status <> 'CANCELADA' AND NOT shipped), count(*) FROM export"
                + " WHERE organization_id = ? AND customer_id IS NOT NULL GROUP BY customer_id", rs -> {
                    Object[] a = slot(m, rs.getObject(1, UUID.class));
                    a[0] = rs.getBigDecimal(2);
                    a[1] = rs.getLong(3);
                    a[2] = rs.getLong(4);
                }, org);
        jdbc.query("SELECT e.customer_id, count(*) FROM pagamento g JOIN export e ON e.id = g.export_id"
                + " AND e.organization_id = g.organization_id WHERE g.organization_id = ? AND g.tipo = 'RECEBIMENTO'"
                + " AND (g.status = 'ATRASADO' OR (g.status = 'PENDENTE' AND g.due_date < ?)) GROUP BY e.customer_id",
                rs -> {
                    slot(m, rs.getObject(1, UUID.class))[3] = rs.getLong(2);
                }, org, hoje);
        jdbc.query("SELECT DISTINCT ON (c.id) c.id, s.risk_level FROM customer c JOIN screening s"
                + " ON s.organization_id = c.organization_id AND " + DOC.formatted("s.document") + " = "
                + DOC.formatted("c.document") + " AND " + DOC.formatted("c.document") + " <> ''"
                + " WHERE c.organization_id = ? AND s.risk_level IS NOT NULL ORDER BY c.id, s.created_at DESC", rs -> {
                    slot(m, rs.getObject(1, UUID.class))[4] = rs.getString(2);
                }, org);
        jdbc.query("SELECT customer_id, max(t) FROM (SELECT customer_id, ocorrido_em AS t FROM cliente_interacao"
                + " WHERE organization_id = ? UNION ALL SELECT customer_id, created_at FROM export"
                + " WHERE organization_id = ? AND customer_id IS NOT NULL) q GROUP BY customer_id", rs -> {
                    Timestamp t = rs.getTimestamp(2);
                    slot(m, rs.getObject(1, UUID.class))[5] = t == null ? null : t.toInstant();
                }, org, org);
        jdbc.query("SELECT c.id, count(o.id), COALESCE(sum(o.valor_estimado) FILTER (WHERE COALESCE(o.moeda, 'USD') = 'USD'), 0)"
                + " FROM customer c JOIN oportunidade o ON o.organization_id = c.organization_id"
                + " AND (o.cliente_id = c.id OR o.cliente_id IN (SELECT k.id FROM crm_cliente k"
                + "   WHERE k.organization_id = c.organization_id AND " + DOC.formatted("k.cnpj") + " = "
                + DOC.formatted("c.document") + " AND " + DOC.formatted("c.document") + " <> ''))"
                + " WHERE c.organization_id = ? AND o.estagio NOT IN ('GANHA', 'PERDIDA') GROUP BY c.id", rs -> {
                    Object[] a = slot(m, rs.getObject(1, UUID.class));
                    a[6] = rs.getLong(2);
                    a[7] = rs.getBigDecimal(3);
                }, org);
        return m.entrySet().stream().map(e -> {
            Object[] a = e.getValue();
            return new Agregado(e.getKey(), (BigDecimal) a[0], (Long) a[1], (Long) a[2], (Long) a[3],
                    (String) a[4], (Instant) a[5], (Long) a[6], (BigDecimal) a[7]);
        }).toList();
    }

    private static Object[] slot(Map<UUID, Object[]> m, UUID id) {
        return m.computeIfAbsent(id, k -> new Object[] {BigDecimal.ZERO, 0L, 0L, 0L, null, null, 0L, BigDecimal.ZERO});
    }

    @Override
    public boolean documentoExiste(UUID org, String doc, UUID excetoId) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM customer WHERE organization_id = ? AND "
                + DOC.formatted("document") + " = ? AND (?::uuid IS NULL OR id <> ?::uuid)", Integer.class, org, doc,
                excetoId, excetoId);
        return n != null && n > 0;
    }

    @Override
    public void inserir(UUID org, UUID id, Gravacao g, UUID usuario) {
        jdbc.update("INSERT INTO customer (id, organization_id, name, nome_fantasia, document, country, cidade, address,"
                + " segmento, contato_nome, contact, contato_email, contato_telefone, website, observacoes, status, version,"
                + " created_by, created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 0, ?, now(), now())",
                id, org, g.razaoSocial(), g.nomeFantasia(), g.documento(), g.paisCodigo(), g.cidade(), g.endereco(),
                g.segmento(), g.contatoNome(), g.contatoNome(), g.contatoEmail(), g.contatoTelefone(), g.website(),
                g.observacoes(), g.status(), usuario);
    }

    @Override
    public boolean atualizar(UUID org, UUID id, Gravacao g, long versao) {
        return jdbc.update("UPDATE customer SET name = ?, nome_fantasia = ?, document = ?, country = ?, cidade = ?,"
                + " address = ?, segmento = ?, contato_nome = ?, contact = ?, contato_email = ?, contato_telefone = ?,"
                + " website = ?, observacoes = ?, status = ?, version = version + 1, updated_at = now()"
                + " WHERE organization_id = ? AND id = ? AND version = ?",
                g.razaoSocial(), g.nomeFantasia(), g.documento(), g.paisCodigo(), g.cidade(), g.endereco(),
                g.segmento(), g.contatoNome(), g.contatoNome(), g.contatoEmail(), g.contatoTelefone(), g.website(),
                g.observacoes(), g.status(), org, id, versao) == 1;
    }

    @Override
    public List<Exportacao> exportacoes(UUID org, UUID clienteId, int limite) {
        return jdbc.query("SELECT id, COALESCE(reference, id::text), status, total_amount, currency, destination_country,"
                + " created_at FROM export WHERE organization_id = ? AND customer_id = ? ORDER BY created_at DESC LIMIT ?",
                (rs, i) -> new Exportacao(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3),
                        rs.getBigDecimal(4), rs.getString(5), rs.getString(6), rs.getTimestamp(7).toInstant()),
                org, clienteId, limite);
    }

    @Override
    public List<Interacao> interacoes(UUID org, UUID clienteId, int limite) {
        return jdbc.query("SELECT i.id, i.tipo, i.descricao, i.ocorrido_em, u.name FROM cliente_interacao i"
                + " LEFT JOIN app_user u ON u.id = i.usuario_id WHERE i.organization_id = ? AND i.customer_id = ?"
                + " ORDER BY i.ocorrido_em DESC LIMIT ?",
                (rs, i) -> new Interacao(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3),
                        rs.getTimestamp(4).toInstant(), rs.getString(5)), org, clienteId, limite);
    }

    @Override
    public void inserirInteracao(UUID org, UUID clienteId, String tipo, String descricao, Instant ocorridoEm,
            UUID usuario) {
        jdbc.update("INSERT INTO cliente_interacao (id, organization_id, customer_id, tipo, descricao, ocorrido_em,"
                + " usuario_id) VALUES (?, ?, ?, ?, ?, ?, ?)", UUID.randomUUID(), org, clienteId, tipo, descricao,
                Timestamp.from(ocorridoEm), usuario);
    }

    @Override
    public List<Oportunidade> oportunidades(UUID org, UUID clienteId) {
        return jdbc.query("SELECT o.id, o.titulo, o.estagio, o.valor_estimado, o.moeda, o.probabilidade,"
                + " o.fechamento_previsto FROM oportunidade o JOIN customer c ON c.id = ? AND c.organization_id = o.organization_id"
                + " WHERE o.organization_id = ? AND (o.cliente_id = c.id OR o.cliente_id IN (SELECT k.id FROM crm_cliente k"
                + "   WHERE k.organization_id = c.organization_id AND " + DOC.formatted("k.cnpj") + " = "
                + DOC.formatted("c.document") + " AND " + DOC.formatted("c.document") + " <> ''))"
                + " ORDER BY o.created_at DESC",
                (rs, i) -> new Oportunidade(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3),
                        rs.getBigDecimal(4), rs.getString(5), (Integer) rs.getObject(6),
                        rs.getObject(7, LocalDate.class)), clienteId, org);
    }

    @Override
    public Optional<String> paisPorNomeOuCodigo(String valor) {
        if (valor == null || valor.isBlank()) {
            return Optional.empty();
        }
        return jdbc.query("SELECT alpha2 FROM country WHERE alpha2 = upper(btrim(?)) OR alpha3 = upper(btrim(?))"
                + " OR lower(name_pt) = lower(btrim(?)) OR lower(name_en) = lower(btrim(?)) LIMIT 1",
                (rs, i) -> rs.getString(1), valor, valor, valor, valor).stream().findFirst();
    }

    private static Linha linha(ResultSet rs) throws SQLException {
        Timestamp u = rs.getTimestamp("updated_at");
        return new Linha(rs.getObject("id", UUID.class), rs.getString("name"), rs.getString("nome_fantasia"),
                rs.getString("document"), rs.getString("pais_codigo"), rs.getString("pais_nome"), rs.getString("cidade"),
                rs.getString("address"), rs.getString("segmento"), rs.getString("contato_nome"),
                rs.getString("contato_email"), rs.getString("contato_telefone"), rs.getString("website"),
                rs.getString("observacoes"), rs.getString("status"), rs.getLong("version"),
                rs.getTimestamp("created_at").toInstant(), u == null ? null : u.toInstant());
    }
}
