package com.eip.modules.bi.adapter.out.persistence;

import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import com.eip.modules.bi.domain.port.out.RelatorioExportacoesPort;

/** Consultas somente leitura do Relatorio de Exportacoes (RLS FORCE + filtro {@code organization_id}). */
@Repository
class RelatorioExportacoesJdbcAdapter implements RelatorioExportacoesPort {

    private static final String SQL = """
            SELECT e.id, COALESCE(e.reference, left(e.id::text, 8)) AS referencia, e.customer_id, c.name AS cliente,
                   upper(btrim(e.destination_country)) AS pais_codigo, COALESCE(p.name_pt, e.destination_country) AS pais,
                   it.product_id, it.produto, it.quantidade, it.unidade, e.total_amount, e.total_cost, e.currency, e.incoterm,
                   po.name AS porto, COALESCE(b.ata, b.etd, e.shipped_at::date) AS data_embarque, e.status, b.status AS status_embarque,
                   e.shipped, COALESCE(d.numero_oficial, d.reference) AS due, e.created_at
              FROM export e
              LEFT JOIN customer c ON c.id = e.customer_id AND c.organization_id = e.organization_id
              LEFT JOIN country p ON p.alpha2 = upper(btrim(e.destination_country))
              LEFT JOIN LATERAL (SELECT i.product_id, COALESCE(pr.name, pr.description, i.description) AS produto,
                       sum(i.quantity) OVER () AS quantidade, pr.unit AS unidade FROM export_item i
                       LEFT JOIN product pr ON pr.id = i.product_id AND pr.organization_id = i.organization_id
                      WHERE i.export_id = e.id AND i.organization_id = e.organization_id
                      ORDER BY i.quantity * COALESCE(i.unit_price, 0) DESC NULLS LAST LIMIT 1) it ON true
              LEFT JOIN LATERAL (SELECT * FROM embarque x WHERE x.export_id = e.id AND x.organization_id = e.organization_id
                       AND x.status <> 'CANCELADO' ORDER BY x.created_at DESC LIMIT 1) b ON true
              LEFT JOIN porto po ON po.id = b.porto_origem_id
              LEFT JOIN LATERAL (SELECT * FROM due_declaration y WHERE y.organization_id = e.organization_id
                       AND (y.id = b.due_id OR y.export_id = e.id) ORDER BY (y.id = b.due_id) DESC, y.created_at DESC LIMIT 1) d ON true
             WHERE e.organization_id = ? AND e.status <> 'CANCELADA'
             ORDER BY e.created_at DESC
             LIMIT 5000
            """;

    private final JdbcTemplate jdbc;

    RelatorioExportacoesJdbcAdapter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<Linha> linhas(UUID org) {
        return jdbc.query(SQL, (rs, i) -> {
            Timestamp t = rs.getTimestamp("created_at");
            return new Linha(rs.getObject("id", UUID.class), rs.getString("referencia"), rs.getObject("customer_id", UUID.class),
                    rs.getString("cliente"), rs.getString("pais_codigo"), rs.getString("pais"),
                    rs.getObject("product_id", UUID.class), rs.getString("produto"), rs.getBigDecimal("quantidade"),
                    rs.getString("unidade"), rs.getBigDecimal("total_amount"), rs.getBigDecimal("total_cost"),
                    rs.getString("currency"), rs.getString("incoterm"), rs.getString("porto"),
                    rs.getObject("data_embarque", LocalDate.class), rs.getString("status"), rs.getString("status_embarque"),
                    rs.getBoolean("shipped"), rs.getString("due"), t == null ? null : t.toInstant());
        }, org);
    }

    @Override
    public List<Opcao> paises(UUID org) {
        return jdbc.query("SELECT DISTINCT upper(btrim(e.destination_country)), COALESCE(p.name_pt, e.destination_country)"
                + " FROM export e LEFT JOIN country p ON p.alpha2 = upper(btrim(e.destination_country))"
                + " WHERE e.organization_id = ? AND e.destination_country IS NOT NULL ORDER BY 2",
                (rs, i) -> new Opcao(rs.getString(1), rs.getString(2)), org);
    }

    @Override
    public List<Opcao> produtos(UUID org) {
        return jdbc.query("SELECT id::text, COALESCE(name, description) FROM product WHERE organization_id = ? ORDER BY 2",
                (rs, i) -> new Opcao(rs.getString(1), rs.getString(2)), org);
    }

    @Override
    public List<Opcao> clientes(UUID org) {
        return jdbc.query("SELECT id::text, name FROM customer WHERE organization_id = ? ORDER BY name",
                (rs, i) -> new Opcao(rs.getString(1), rs.getString(2)), org);
    }
}
