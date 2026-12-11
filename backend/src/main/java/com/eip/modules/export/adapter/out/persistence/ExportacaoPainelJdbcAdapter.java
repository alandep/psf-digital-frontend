package com.eip.modules.export.adapter.out.persistence;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import com.eip.modules.export.domain.port.out.ExportacaoPainelPort;

/**
 * JDBC da leitura consolidada de exportacoes. Consultas fixas e parametrizadas; roda na transacao do chamador (RLS
 * FORCE) e filtra {@code organization_id} explicitamente.
 */
@Repository
class ExportacaoPainelJdbcAdapter implements ExportacaoPainelPort {

    private static final String SELECT = "SELECT e.id, e.reference, e.status, e.destination_country, e.incoterm,"
            + " e.currency, e.total_amount, e.total_cost, e.shipped, e.shipped_at, e.created_at, e.updated_at,"
            + " e.customer_id, c.name AS customer_name, c.country AS customer_country, d.origem, d.dados::text AS dados"
            + " FROM export e"
            + " LEFT JOIN customer c ON c.id = e.customer_id AND c.organization_id = e.organization_id"
            + " LEFT JOIN export_detalhe d ON d.export_id = e.id AND d.organization_id = e.organization_id"
            + " WHERE e.organization_id = ?";

    private final JdbcTemplate jdbc;

    ExportacaoPainelJdbcAdapter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<Linha> exportacoes(UUID org, int limite) {
        return jdbc.query(SELECT + " ORDER BY e.created_at DESC LIMIT ?", (rs, i) -> linha(rs), org, limite);
    }

    @Override
    public Optional<Linha> exportacao(UUID org, UUID id) {
        return jdbc.query(SELECT + " AND e.id = ?", (rs, i) -> linha(rs), org, id).stream().findFirst();
    }

    private static Linha linha(ResultSet rs) throws SQLException {
        return new Linha(rs.getObject("id", UUID.class), rs.getString("reference"), rs.getString("status"),
                rs.getString("destination_country"), rs.getString("incoterm"), rs.getString("currency"),
                rs.getBigDecimal("total_amount"), rs.getBigDecimal("total_cost"), rs.getBoolean("shipped"),
                rs.getObject("shipped_at", java.time.OffsetDateTime.class),
                rs.getObject("created_at", java.time.OffsetDateTime.class),
                rs.getObject("updated_at", java.time.OffsetDateTime.class),
                rs.getObject("customer_id", UUID.class), rs.getString("customer_name"),
                rs.getString("customer_country"), rs.getString("origem"), rs.getString("dados"));
    }

    @Override
    public List<Item> itens(UUID org, Collection<UUID> ids) {
        if (ids.isEmpty()) {
            return List.of();
        }
        List<Item> out = new ArrayList<>();
        jdbc.query(con -> {
            var ps = con.prepareStatement("SELECT i.export_id, i.product_id, i.description,"
                    + " COALESCE(p.name, p.description) AS produto, p.ncm, i.quantity, i.unit_price, p.unit"
                    + " FROM export_item i LEFT JOIN product p ON p.id = i.product_id"
                    + " AND p.organization_id = i.organization_id"
                    + " WHERE i.organization_id = ? AND i.export_id = ANY (?) ORDER BY i.export_id, i.id");
            ps.setObject(1, org);
            ps.setArray(2, con.createArrayOf("uuid", ids.toArray()));
            return ps;
        }, rs -> {
            out.add(new Item(rs.getObject("export_id", UUID.class), rs.getObject("product_id", UUID.class),
                    rs.getString("description"), rs.getString("produto"), rs.getString("ncm"),
                    rs.getBigDecimal("quantity"), rs.getBigDecimal("unit_price"), rs.getString("unit")));
        });
        return out;
    }

    @Override
    public Map<UUID, Embarque> embarques(UUID org, Collection<UUID> ids) {
        Map<UUID, Embarque> out = new HashMap<>();
        if (ids.isEmpty()) {
            return out;
        }
        // Embarque mais recente nao cancelado de cada exportacao.
        jdbc.query(con -> {
            var ps = con.prepareStatement("SELECT DISTINCT ON (b.export_id) b.export_id, b.status, b.etd, b.eta,"
                    + " b.eta_original, b.ata, po.name AS origem, pd.name AS destino, n.name AS navio, b.booking_number"
                    + " FROM embarque b"
                    + " LEFT JOIN porto po ON po.id = b.porto_origem_id AND po.organization_id = b.organization_id"
                    + " LEFT JOIN porto pd ON pd.id = b.porto_destino_id AND pd.organization_id = b.organization_id"
                    + " LEFT JOIN navio n ON n.id = b.navio_id AND n.organization_id = b.organization_id"
                    + " WHERE b.organization_id = ? AND b.export_id = ANY (?) AND b.status <> 'CANCELADO'"
                    + " ORDER BY b.export_id, b.created_at DESC");
            ps.setObject(1, org);
            ps.setArray(2, con.createArrayOf("uuid", ids.toArray()));
            return ps;
        }, rs -> {
            UUID id = rs.getObject("export_id", UUID.class);
            out.put(id, new Embarque(id, rs.getString("status"), rs.getObject("etd", LocalDate.class),
                    rs.getObject("eta", LocalDate.class), rs.getObject("eta_original", LocalDate.class),
                    rs.getObject("ata", LocalDate.class), rs.getString("origem"), rs.getString("destino"),
                    rs.getString("navio"), rs.getString("booking_number")));
        });
        return out;
    }

    @Override
    public Map<UUID, Documentos> documentos(UUID org, Collection<UUID> ids) {
        Map<UUID, Documentos> out = new HashMap<>();
        if (ids.isEmpty()) {
            return out;
        }
        jdbc.query(con -> {
            var ps = con.prepareStatement("SELECT x.id,"
                    + " (SELECT d.status FROM due_declaration d WHERE d.organization_id = ? AND d.export_id = x.id"
                    + "   ORDER BY d.created_at DESC LIMIT 1) AS due_status,"
                    + " (SELECT d.numero_oficial FROM due_declaration d WHERE d.organization_id = ? AND d.export_id = x.id"
                    + "   ORDER BY d.created_at DESC LIMIT 1) AS due_numero,"
                    + " (SELECT count(*) FROM commercial_invoice ci WHERE ci.organization_id = ? AND ci.export_id = x.id"
                    + "   AND ci.status <> 'ARQUIVADA') AS invoices,"
                    + " (SELECT count(*) FROM packing_list pl JOIN embarque b ON b.id = pl.embarque_id"
                    + "   WHERE pl.organization_id = ? AND b.export_id = x.id) AS packing_lists,"
                    + " (SELECT count(*) FROM bill_of_lading bl WHERE bl.organization_id = ? AND bl.export_id = x.id) AS bls,"
                    + " (SELECT string_agg(DISTINCT c.tipo, ',') FROM export_certificate c WHERE c.organization_id = ?"
                    + "   AND c.export_id = x.id AND c.status IN ('EMITIDO','VALIDO','VINCULADO')"
                    + "   AND (c.expiry_date IS NULL OR c.expiry_date >= current_date)) AS cert_validos,"
                    + " (SELECT count(*) FROM export_certificate c WHERE c.organization_id = ? AND c.export_id = x.id"
                    + "   AND (c.status = 'VENCIDO' OR (c.expiry_date IS NOT NULL AND c.expiry_date < current_date"
                    + "   AND c.status <> 'ARQUIVADO'))) AS cert_vencidos"
                    + " FROM unnest(?::uuid[]) AS x(id)");
            for (int i = 1; i <= 7; i++) {
                ps.setObject(i, org);
            }
            ps.setArray(8, con.createArrayOf("uuid", ids.toArray()));
            return ps;
        }, rs -> {
            UUID id = rs.getObject("id", UUID.class);
            String cert = rs.getString("cert_validos");
            out.put(id, new Documentos(id, rs.getString("due_status"), rs.getString("due_numero"),
                    rs.getInt("invoices"), rs.getInt("packing_lists"), rs.getInt("bls"),
                    cert == null || cert.isBlank() ? List.of() : List.of(cert.split(",")),
                    rs.getInt("cert_vencidos")));
        });
        return out;
    }

    @Override
    public List<Exigencia> exigenciasObrigatorias(UUID org) {
        return jdbc.query("SELECT country, ncm_prefix, tipo, issuing_authority FROM certificate_requirement"
                + " WHERE level = 'OBRIGATORIO' AND (organization_id IS NULL OR organization_id = ?)",
                (rs, i) -> new Exigencia(rs.getString("country"), rs.getString("ncm_prefix"), rs.getString("tipo"),
                        rs.getString("issuing_authority")), org);
    }

    @Override
    public Optional<Siscomex> ultimoTesteSiscomex(UUID org) {
        return jdbc.query("SELECT status, tested_at, latency_ms FROM integration_check_result"
                + " WHERE organization_id = ? AND provider = 'SISCOMEX' ORDER BY tested_at DESC LIMIT 1",
                (rs, i) -> new Siscomex(rs.getString("status"),
                        rs.getObject("tested_at", java.time.OffsetDateTime.class),
                        (Integer) rs.getObject("latency_ms")), org).stream().findFirst();
    }

    @Override
    public void atualizarCliente(UUID org, UUID exportId, UUID clienteId) {
        jdbc.update("UPDATE export SET customer_id = ? WHERE organization_id = ? AND id = ? AND status = 'RASCUNHO'",
                clienteId, org, exportId);
    }

    @Override
    public void salvarDetalhe(UUID org, UUID exportId, String dadosJson, String origem, UUID usuario) {
        jdbc.update("INSERT INTO export_detalhe (export_id, organization_id, dados, origem, updated_by, updated_at)"
                + " VALUES (?, ?, ?::jsonb, ?, ?, now())"
                + " ON CONFLICT (export_id) DO UPDATE SET dados = EXCLUDED.dados, updated_by = EXCLUDED.updated_by,"
                + " updated_at = now()", exportId, org, dadosJson, origem, usuario);
    }

    @Override
    public List<Ref> clientes(UUID org) {
        return jdbc.query("SELECT id, name, country FROM customer WHERE organization_id = ? ORDER BY name LIMIT 2000",
                (rs, i) -> new Ref(rs.getObject("id", UUID.class), rs.getString("name"), rs.getString("country")), org);
    }

    @Override
    public List<Ref> produtos(UUID org) {
        return jdbc.query("SELECT id, COALESCE(name, description) AS nome, ncm FROM product"
                + " WHERE organization_id = ? AND deleted_at IS NULL ORDER BY 2 LIMIT 2000",
                (rs, i) -> new Ref(rs.getObject("id", UUID.class), rs.getString("nome"), rs.getString("ncm")), org);
    }
}
