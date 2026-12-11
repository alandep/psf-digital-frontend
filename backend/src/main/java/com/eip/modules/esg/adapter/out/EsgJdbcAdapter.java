package com.eip.modules.esg.adapter.out;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import com.eip.modules.esg.domain.EsgPort;

/** ESG via JDBC (RLS FORCE + filtro {@code organization_id}); somente leitura das tabelas de exportacao/logistica. */
@Repository
class EsgJdbcAdapter implements EsgPort {

    private static final String OPERACOES = """
            SELECT e.id, COALESCE(e.reference, left(e.id::text, 8)) AS referencia, c.name AS cliente,
                   upper(btrim(e.destination_country)) AS destino_codigo, COALESCE(pd.name_pt, e.destination_country) AS destino_nome,
                   it.produto_nome, it.ncm, it.product_id, it.qtd_itens, it.unidade_itens,
                   b.modal, po.name AS porto_origem, pdst.name AS porto_destino, pl.total_net_weight, bl.gross_weight_kg,
                   b.quantity, b.unit, (b.invoice_id IS NOT NULL) AS tem_invoice,
                   (b.packing_list_id IS NOT NULL) AS tem_packing, (b.bill_of_lading_id IS NOT NULL) AS tem_bl,
                   (b.certificate_id IS NOT NULL OR EXISTS (SELECT 1 FROM export_certificate x
                      WHERE x.organization_id = e.organization_id AND x.export_id = e.id
                        AND x.status IN ('EMITIDO','VALIDO','VINCULADO'))) AS tem_cert,
                   e.created_at
              FROM export e
              LEFT JOIN customer c ON c.id = e.customer_id AND c.organization_id = e.organization_id
              LEFT JOIN country pd ON pd.alpha2 = upper(btrim(e.destination_country))
              LEFT JOIN LATERAL (
                    SELECT i.product_id, COALESCE(p.name, p.description, i.description) AS produto_nome, p.ncm,
                           sum(i.quantity) OVER () AS qtd_itens, p.unit AS unidade_itens
                      FROM export_item i LEFT JOIN product p ON p.id = i.product_id AND p.organization_id = i.organization_id
                     WHERE i.export_id = e.id AND i.organization_id = e.organization_id
                     ORDER BY i.quantity * COALESCE(i.unit_price, 0) DESC NULLS LAST LIMIT 1) it ON true
              LEFT JOIN LATERAL (
                    SELECT * FROM embarque x WHERE x.export_id = e.id AND x.organization_id = e.organization_id
                       AND x.status <> 'CANCELADO' ORDER BY x.created_at DESC LIMIT 1) b ON true
              LEFT JOIN porto po ON po.id = b.porto_origem_id
              LEFT JOIN porto pdst ON pdst.id = b.porto_destino_id
              LEFT JOIN packing_list pl ON pl.id = b.packing_list_id
              LEFT JOIN bill_of_lading bl ON bl.id = b.bill_of_lading_id
             WHERE e.organization_id = ? AND e.status <> 'CANCELADA'
             ORDER BY e.created_at DESC
            """;

    private static final String CERTS = "SELECT k.id, k.tipo, k.emissor, k.numero, k.valido_de, k.valido_ate, k.export_id,"
            + " COALESCE(e.reference, left(e.id::text, 8)) AS export_ref, k.product_id, COALESCE(p.name, p.description) AS produto,"
            + " k.observacoes, k.version, k.created_at FROM esg_certificacao k"
            + " LEFT JOIN export e ON e.id = k.export_id AND e.organization_id = k.organization_id"
            + " LEFT JOIN product p ON p.id = k.product_id AND p.organization_id = k.organization_id"
            + " WHERE k.organization_id = ?";

    private final JdbcTemplate jdbc;

    EsgJdbcAdapter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<Operacao> operacoes(UUID org) {
        return jdbc.query(OPERACOES, (rs, i) -> new Operacao(rs.getObject("id", UUID.class), rs.getString("referencia"),
                rs.getString("cliente"), rs.getString("destino_codigo"), rs.getString("destino_nome"),
                rs.getString("produto_nome"), rs.getString("ncm"), rs.getObject("product_id", UUID.class), rs.getString("modal"),
                rs.getString("porto_origem"), rs.getString("porto_destino"), rs.getBigDecimal("total_net_weight"),
                rs.getBigDecimal("gross_weight_kg"), rs.getBigDecimal("quantity"), rs.getString("unit"),
                rs.getBigDecimal("qtd_itens"), rs.getString("unidade_itens"), rs.getBoolean("tem_invoice"),
                rs.getBoolean("tem_packing"), rs.getBoolean("tem_bl"), rs.getBoolean("tem_cert"),
                rs.getTimestamp("created_at").toInstant()), org);
    }

    @Override
    public List<UUID[]> produtosPorExportacao(UUID org) {
        return jdbc.query("SELECT DISTINCT export_id, product_id FROM export_item WHERE organization_id = ?"
                + " AND product_id IS NOT NULL", (rs, i) -> new UUID[] {rs.getObject(1, UUID.class), rs.getObject(2, UUID.class)},
                org);
    }

    @Override
    public List<Certificacao> certificacoes(UUID org) {
        return jdbc.query(CERTS + " ORDER BY k.valido_ate DESC", (rs, i) -> cert(rs), org);
    }

    @Override
    public Optional<Certificacao> certificacao(UUID org, UUID id) {
        return jdbc.query(CERTS + " AND k.id = ?", (rs, i) -> cert(rs), org, id).stream().findFirst();
    }

    @Override
    public boolean numeroExiste(UUID org, String tipo, String numero, UUID excetoId) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM esg_certificacao WHERE organization_id = ? AND tipo = ?"
                + " AND lower(numero) = lower(?) AND (?::uuid IS NULL OR id <> ?::uuid)", Integer.class, org, tipo, numero,
                excetoId, excetoId);
        return n != null && n > 0;
    }

    @Override
    public boolean exportacaoExiste(UUID org, UUID id) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM export WHERE organization_id = ? AND id = ?", Integer.class,
                org, id);
        return n != null && n > 0;
    }

    @Override
    public boolean produtoExiste(UUID org, UUID id) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM product WHERE organization_id = ? AND id = ?", Integer.class,
                org, id);
        return n != null && n > 0;
    }

    @Override
    public List<Opcao> exportacoes(UUID org) {
        return jdbc.query("SELECT e.id, COALESCE(e.reference, left(e.id::text, 8)), c.name FROM export e"
                + " LEFT JOIN customer c ON c.id = e.customer_id AND c.organization_id = e.organization_id"
                + " WHERE e.organization_id = ? AND e.status <> 'CANCELADA' ORDER BY e.created_at DESC LIMIT 500",
                (rs, i) -> new Opcao(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3)), org);
    }

    @Override
    public List<Opcao> produtos(UUID org) {
        return jdbc.query("SELECT id, COALESCE(name, description), ncm FROM product WHERE organization_id = ?"
                + " ORDER BY COALESCE(name, description)", (rs, i) -> new Opcao(rs.getObject(1, UUID.class), rs.getString(2),
                        rs.getString(3)), org);
    }

    @Override
    public void inserir(UUID org, UUID id, Gravacao g, UUID usuario) {
        jdbc.update("INSERT INTO esg_certificacao (id, organization_id, tipo, emissor, numero, valido_de, valido_ate, export_id,"
                + " product_id, observacoes, storage_key, version, created_by, created_at, updated_at)"
                + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 0, ?, now(), now())", id, org, g.tipo(), g.emissor(), g.numero(),
                g.validoDe(), g.validoAte(), g.exportId(), g.produtoId(), g.observacoes(), g.storageKey(), usuario);
    }

    @Override
    public boolean atualizar(UUID org, UUID id, Gravacao g, long versao) {
        return jdbc.update("UPDATE esg_certificacao SET tipo = ?, emissor = ?, numero = ?, valido_de = ?, valido_ate = ?,"
                + " export_id = ?, product_id = ?, observacoes = ?, version = version + 1, updated_at = now()"
                + " WHERE organization_id = ? AND id = ? AND version = ?", g.tipo(), g.emissor(), g.numero(), g.validoDe(),
                g.validoAte(), g.exportId(), g.produtoId(), g.observacoes(), org, id, versao) == 1;
    }

    @Override
    public boolean remover(UUID org, UUID id) {
        return jdbc.update("DELETE FROM esg_certificacao WHERE organization_id = ? AND id = ?", org, id) == 1;
    }

    private static Certificacao cert(ResultSet rs) throws SQLException {
        Timestamp t = rs.getTimestamp("created_at");
        return new Certificacao(rs.getObject("id", UUID.class), rs.getString("tipo"), rs.getString("emissor"),
                rs.getString("numero"), rs.getObject("valido_de", LocalDate.class), rs.getObject("valido_ate", LocalDate.class),
                rs.getObject("export_id", UUID.class), rs.getString("export_ref"), rs.getObject("product_id", UUID.class),
                rs.getString("produto"), rs.getString("observacoes"), rs.getLong("version"), t == null ? null : t.toInstant());
    }
}
