package com.eip.modules.bi.adapter.out.persistence;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import com.eip.modules.bi.domain.port.out.RelatoriosOperacionaisPort;

/** Consultas somente leitura dos relatorios Logistico e de Compliance (RLS FORCE + filtro {@code organization_id}). */
@Repository
class RelatoriosOperacionaisJdbcAdapter implements RelatoriosOperacionaisPort {

    private final JdbcTemplate jdbc;

    RelatoriosOperacionaisJdbcAdapter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<Embarque> embarques(UUID org) {
        return jdbc.query("""
                SELECT b.id, COALESCE(b.shipment_number, b.reference, left(b.id::text, 8)) AS ref, n.name AS navio,
                       po.name AS origem, pd.name AS destino, upper(btrim(pd.country)) AS destino_pais,
                       (SELECT count(*) FROM container c WHERE c.embarque_id = b.id AND c.organization_id = b.organization_id) AS ctnrs,
                       b.etd, b.eta, b.eta_original, b.ata, b.status,
                       COALESCE(NULLIF(btrim(b.shipping_company), ''), t.name) AS armador,
                       CASE WHEN b.freight_cost IS NULL AND b.insurance_cost IS NULL AND b.port_charges IS NULL THEN NULL
                            ELSE COALESCE(b.freight_cost, 0) + COALESCE(b.insurance_cost, 0) + COALESCE(b.port_charges, 0) END AS custo,
                       COALESCE(b.currency, 'USD') AS moeda
                  FROM embarque b
                  LEFT JOIN navio n ON n.id = b.navio_id
                  LEFT JOIN porto po ON po.id = b.porto_origem_id
                  LEFT JOIN porto pd ON pd.id = b.porto_destino_id
                  LEFT JOIN transportadora t ON t.id = b.transportadora_id
                 WHERE b.organization_id = ? AND b.status <> 'CANCELADO'
                 ORDER BY b.etd DESC NULLS LAST LIMIT 5000
                """, (rs, i) -> new Embarque(rs.getObject("id", UUID.class), rs.getString("ref"), rs.getString("navio"),
                rs.getString("origem"), rs.getString("destino"), rs.getString("destino_pais"), rs.getInt("ctnrs"),
                rs.getObject("etd", LocalDate.class), rs.getObject("eta", LocalDate.class),
                rs.getObject("eta_original", LocalDate.class), rs.getObject("ata", LocalDate.class), rs.getString("status"),
                rs.getString("armador"), rs.getBigDecimal("custo"), rs.getString("moeda")), org);
    }

    @Override
    public Conformidade conformidade(UUID org, LocalDate hoje) {
        boolean cred = n("SELECT count(*) FROM integration_credential WHERE organization_id = ? AND provider = 'SISCOMEX'", org) > 0;
        long emb = n("SELECT count(*) FROM export e WHERE e.organization_id = ? AND e.status = 'CONFIRMADA' AND (e.shipped OR EXISTS"
                + " (SELECT 1 FROM embarque b WHERE b.export_id = e.id AND b.organization_id = e.organization_id"
                + " AND b.status IN ('EM_TRANSITO','ENTREGUE')))", org);
        long embDue = n("SELECT count(*) FROM export e WHERE e.organization_id = ? AND e.status = 'CONFIRMADA' AND (e.shipped OR EXISTS"
                + " (SELECT 1 FROM embarque b WHERE b.export_id = e.id AND b.organization_id = e.organization_id"
                + " AND b.status IN ('EM_TRANSITO','ENTREGUE'))) AND (EXISTS (SELECT 1 FROM due_declaration d"
                + " WHERE d.organization_id = e.organization_id AND d.export_id = e.id) OR EXISTS (SELECT 1 FROM embarque b"
                + " WHERE b.export_id = e.id AND b.organization_id = e.organization_id AND b.due_id IS NOT NULL))", org);
        long conf = n("SELECT count(*) FROM export WHERE organization_id = ? AND status = 'CONFIRMADA'", org);
        long confInv = n("SELECT count(*) FROM export e WHERE e.organization_id = ? AND e.status = 'CONFIRMADA' AND EXISTS"
                + " (SELECT 1 FROM embarque b WHERE b.export_id = e.id AND b.organization_id = e.organization_id"
                + " AND b.invoice_id IS NOT NULL)", org);
        long certOk = n2("SELECT count(*) FROM export_certificate WHERE organization_id = ? AND status IN ('EMITIDO','VALIDO','VINCULADO')"
                + " AND (expiry_date IS NULL OR expiry_date >= ?)", org, hoje);
        long certVenc = n2("SELECT count(*) FROM export_certificate WHERE organization_id = ? AND status <> 'ARQUIVADO'"
                + " AND (status = 'VENCIDO' OR expiry_date < ?)", org, hoje);
        long certProx = n3("SELECT count(*) FROM export_certificate WHERE organization_id = ? AND status IN ('EMITIDO','VALIDO','VINCULADO')"
                + " AND expiry_date BETWEEN ? AND ?", org, hoje, hoje.plusDays(30));
        List<LocalDate> prox = jdbc.queryForList("SELECT min(expiry_date) FROM export_certificate WHERE organization_id = ?"
                + " AND status IN ('EMITIDO','VALIDO','VINCULADO') AND expiry_date >= ?", LocalDate.class, org, hoje);
        long cli = n("SELECT count(*) FROM customer WHERE organization_id = ? AND COALESCE(status, 'ATIVO') = 'ATIVO'", org);
        long cliScr = n("SELECT count(*) FROM customer c WHERE c.organization_id = ? AND COALESCE(c.status, 'ATIVO') = 'ATIVO'"
                + " AND btrim(COALESCE(c.document, '')) <> '' AND EXISTS (SELECT 1 FROM screening s WHERE s.organization_id = c.organization_id"
                + " AND upper(regexp_replace(COALESCE(s.document, ''), '[^A-Za-z0-9]', '', 'g'))"
                + "   = upper(regexp_replace(c.document, '[^A-Za-z0-9]', '', 'g')))", org);
        long rv = n2("SELECT count(*) FROM pagamento WHERE organization_id = ? AND tipo = 'RECEBIMENTO' AND (status = 'ATRASADO'"
                + " OR (status = 'PENDENTE' AND due_date < ?))", org, hoje);
        BigDecimal vv = jdbc.queryForObject("SELECT COALESCE(sum(amount), 0) FROM pagamento WHERE organization_id = ? AND tipo = 'RECEBIMENTO'"
                + " AND (status = 'ATRASADO' OR (status = 'PENDENTE' AND due_date < ?)) AND COALESCE(currency, 'USD') = 'USD'",
                BigDecimal.class, org, hoje);
        long esgOk = n3("SELECT count(*) FROM esg_certificacao WHERE organization_id = ? AND valido_de <= ? AND valido_ate >= ?", org,
                hoje, hoje);
        long esgVenc = n2("SELECT count(*) FROM esg_certificacao WHERE organization_id = ? AND valido_ate < ?", org, hoje);
        List<LocalDate> ult = jdbc.queryForList("SELECT max(created_at)::date FROM export WHERE organization_id = ?", LocalDate.class, org);
        return new Conformidade(cred, emb, embDue, conf, confInv, certOk, certVenc, certProx, prox.isEmpty() ? null : prox.get(0), cli,
                cliScr, rv, vv, esgOk, esgVenc, ult.isEmpty() ? null : ult.get(0));
    }

    private long n(String sql, UUID org) {
        Long v = jdbc.queryForObject(sql, Long.class, org);
        return v == null ? 0 : v;
    }

    private long n2(String sql, UUID org, LocalDate d) {
        Long v = jdbc.queryForObject(sql, Long.class, org, d);
        return v == null ? 0 : v;
    }

    private long n3(String sql, UUID org, LocalDate a, LocalDate b) {
        Long v = jdbc.queryForObject(sql, Long.class, org, a, b);
        return v == null ? 0 : v;
    }
}
