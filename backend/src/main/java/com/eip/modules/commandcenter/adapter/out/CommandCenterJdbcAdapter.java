package com.eip.modules.commandcenter.adapter.out;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import com.eip.modules.commandcenter.domain.CommandCenterPort;

/** Consultas somente leitura (RLS FORCE + filtro {@code organization_id}). */
@Repository
class CommandCenterJdbcAdapter implements CommandCenterPort {

    private static final String BASE = """
            SELECT e.id, COALESCE(e.reference, left(e.id::text, 8)) AS referencia, c.name AS cliente,
                   COALESCE(b.commodity, it.produto) AS produto, po.name AS origem_porto, upper(btrim(po.country)) AS origem_pais,
                   pd.name AS destino_porto, COALESCE(upper(btrim(pd.country)), upper(btrim(e.destination_country))) AS destino_pais,
                   b.status AS status_embarque, b.etd, b.eta, b.eta_original, b.ata, b.delay_risk_score,
                   e.total_amount, e.currency, (b.invoice_id IS NOT NULL) AS tem_invoice, (b.packing_list_id IS NOT NULL) AS tem_packing,
                   (b.bill_of_lading_id IS NOT NULL) AS tem_bl,
                   (b.certificate_id IS NOT NULL OR EXISTS (SELECT 1 FROM export_certificate x WHERE x.organization_id = e.organization_id
                      AND x.export_id = e.id AND x.status IN ('EMITIDO','VALIDO','VINCULADO'))) AS tem_cert,
                   ci.issue_date AS invoice_emitida, pl.issue_date AS packing_emitido, e.created_at, e.shipped_at,
                   COALESCE(g.total, 0) AS recebimentos, COALESCE(g.pagos, 0) AS pagos, g.ultimo
              FROM export e
              LEFT JOIN customer c ON c.id = e.customer_id AND c.organization_id = e.organization_id
              LEFT JOIN LATERAL (SELECT COALESCE(p.name, p.description, i.description) AS produto FROM export_item i
                     LEFT JOIN product p ON p.id = i.product_id AND p.organization_id = i.organization_id
                    WHERE i.export_id = e.id AND i.organization_id = e.organization_id
                    ORDER BY i.quantity * COALESCE(i.unit_price, 0) DESC NULLS LAST LIMIT 1) it ON true
              LEFT JOIN LATERAL (SELECT * FROM embarque x WHERE x.export_id = e.id AND x.organization_id = e.organization_id
                      AND x.status <> 'CANCELADO' ORDER BY x.created_at DESC LIMIT 1) b ON true
              LEFT JOIN porto po ON po.id = b.porto_origem_id
              LEFT JOIN porto pd ON pd.id = b.porto_destino_id
              LEFT JOIN commercial_invoice ci ON ci.id = b.invoice_id
              LEFT JOIN packing_list pl ON pl.id = b.packing_list_id
              LEFT JOIN LATERAL (SELECT count(*) AS total, count(*) FILTER (WHERE status = 'PAGO') AS pagos, max(paid_at) AS ultimo
                     FROM pagamento WHERE organization_id = e.organization_id AND export_id = e.id AND tipo = 'RECEBIMENTO') g ON true
             WHERE e.organization_id = ? AND e.status = 'CONFIRMADA'
            """;

    private final JdbcTemplate jdbc;

    CommandCenterJdbcAdapter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<Operacao> ativas(UUID org) {
        return jdbc.query(BASE + " AND (b.status IS NULL OR b.status IN ('PLANEJADO','EM_TRANSITO'))"
                + " ORDER BY b.eta NULLS LAST, e.created_at DESC LIMIT 500", (rs, i) -> op(rs), org);
    }

    @Override
    public List<Operacao> porId(UUID org, UUID exportId) {
        return jdbc.query(BASE + " AND e.id = ?", (rs, i) -> op(rs), org, exportId);
    }

    @Override
    public List<Entrega> entregas(UUID org, LocalDate desde) {
        return jdbc.query("SELECT b.export_id, b.eta, b.eta_original, b.ata, e.created_at FROM embarque b"
                + " JOIN export e ON e.id = b.export_id AND e.organization_id = b.organization_id"
                + " WHERE b.organization_id = ? AND b.status = 'ENTREGUE' AND b.ata IS NOT NULL AND b.ata >= ?",
                (rs, i) -> new Entrega(rs.getObject(1, UUID.class), rs.getObject(2, LocalDate.class),
                        rs.getObject(3, LocalDate.class), rs.getObject(4, LocalDate.class), ts(rs, "created_at")), org, desde);
    }

    private static Operacao op(ResultSet rs) throws SQLException {
        return new Operacao(rs.getObject("id", UUID.class), rs.getString("referencia"), rs.getString("cliente"),
                rs.getString("produto"), rs.getString("origem_porto"), rs.getString("origem_pais"),
                rs.getString("destino_porto"), rs.getString("destino_pais"), rs.getString("status_embarque"),
                rs.getObject("etd", LocalDate.class), rs.getObject("eta", LocalDate.class),
                rs.getObject("eta_original", LocalDate.class), rs.getObject("ata", LocalDate.class),
                (Integer) rs.getObject("delay_risk_score"), rs.getBigDecimal("total_amount"), rs.getString("currency"),
                rs.getBoolean("tem_invoice"), rs.getBoolean("tem_packing"), rs.getBoolean("tem_bl"),
                rs.getBoolean("tem_cert"), rs.getObject("invoice_emitida", LocalDate.class),
                rs.getObject("packing_emitido", LocalDate.class), ts(rs, "created_at"), ts(rs, "shipped_at"),
                rs.getLong("recebimentos"), rs.getLong("pagos"), ts(rs, "ultimo"));
    }

    private static Instant ts(ResultSet rs, String c) throws SQLException {
        Timestamp t = rs.getTimestamp(c);
        return t == null ? null : t.toInstant();
    }
}
