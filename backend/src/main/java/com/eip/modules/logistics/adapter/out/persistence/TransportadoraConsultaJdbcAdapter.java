package com.eip.modules.logistics.adapter.out.persistence;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import com.eip.modules.logistics.domain.model.ShipmentStatus;
import com.eip.modules.logistics.domain.port.out.TransportadoraConsultaPort;

/**
 * Adapter JDBC das consultas da tela de transportadoras. Executa na transacao do chamador (RLS
 * FORCE ja aplicado); o {@code organization_id} tambem e filtrado explicitamente. Valores so como
 * parametros.
 */
@Repository
class TransportadoraConsultaJdbcAdapter implements TransportadoraConsultaPort {

    private final JdbcTemplate jdbc;

    TransportadoraConsultaJdbcAdapter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<TransportadoraLinha> transportadoras(UUID org) {
        return jdbc.query("SELECT id, COALESCE(NULLIF(legal_name, ''), name) AS razao_social,"
                + " trade_name, cnpj, primary_modal, country, state, city, status"
                + " FROM transportadora WHERE organization_id = ?",
                (rs, i) -> new TransportadoraLinha(
                        rs.getObject("id", UUID.class), rs.getString("razao_social"),
                        rs.getString("trade_name"), rs.getString("cnpj"), rs.getString("primary_modal"),
                        rs.getString("country"), rs.getString("state"), rs.getString("city"),
                        rs.getString("status")),
                org);
    }

    @Override
    public List<EntregaLinha> entregas(UUID org) {
        return jdbc.query("SELECT id, transportadora_id, eta, ata, quantity, unit, freight_cost, currency"
                + " FROM embarque WHERE organization_id = ? AND status = 'ENTREGUE'"
                + " AND transportadora_id IS NOT NULL",
                (rs, i) -> new EntregaLinha(
                        rs.getObject("id", UUID.class), rs.getObject("transportadora_id", UUID.class),
                        rs.getObject("eta", LocalDate.class), rs.getObject("ata", LocalDate.class),
                        rs.getBigDecimal("quantity"), rs.getString("unit"),
                        rs.getBigDecimal("freight_cost"), rs.getString("currency")),
                org);
    }

    /**
     * {@code version} is read through {@code to_jsonb} so the query also runs while the column
     * does not exist yet (value 0); it is picked up as soon as the column is added.
     */
    @Override
    public Optional<CadastroLinha> cadastro(UUID org, UUID id) {
        return jdbc.query("SELECT t.id, COALESCE(NULLIF(t.legal_name, ''), t.name) AS razao_social,"
                + " t.trade_name, t.cnpj, t.primary_modal, t.country, t.state, t.city, t.address,"
                + " t.contact_name, t.phone, t.email, t.website, t.status, t.created_at,"
                + " COALESCE(t.updated_at, t.created_at) AS updated_at,"
                + " t.version AS version"
                + " FROM transportadora t WHERE t.organization_id = ? AND t.id = ?",
                (rs, i) -> new CadastroLinha(
                        rs.getObject("id", UUID.class), rs.getString("razao_social"),
                        rs.getString("trade_name"), rs.getString("cnpj"), rs.getString("primary_modal"),
                        rs.getString("country"), rs.getString("state"), rs.getString("city"),
                        rs.getString("address"), rs.getString("contact_name"), rs.getString("phone"),
                        rs.getString("email"), rs.getString("website"), rs.getString("status"),
                        instant(rs, "created_at"), instant(rs, "updated_at"), rs.getLong("version")),
                org, id).stream().findFirst();
    }

    @Override
    public List<EmbarqueLigadoLinha> embarquesLigados(UUID org, UUID transportadoraId) {
        return jdbc.query("SELECT e.id, e.shipment_number,"
                + " COALESCE(pro.nome, po.name) AS origem_nome, COALESCE(pro.pais, NULLIF(po.country, '')) AS origem_pais,"
                + " e.porto_destino_id, COALESCE(prd.nome, pd.name) AS destino_nome,"
                + " COALESCE(prd.pais, NULLIF(pd.country, '')) AS destino_pais,"
                + " COALESCE(prt.nome, pt.name) AS transb_nome, COALESCE(prt.pais, NULLIF(pt.country, '')) AS transb_pais,"
                + " e.modal, e.quantity, e.unit, e.etd, e.eta, e.ata, e.status,"
                + " (CASE WHEN e.due_id IS NULL THEN 0 ELSE 1 END + CASE WHEN e.re_id IS NULL THEN 0 ELSE 1 END"
                + " + CASE WHEN e.invoice_id IS NULL THEN 0 ELSE 1 END"
                + " + CASE WHEN e.packing_list_id IS NULL THEN 0 ELSE 1 END"
                + " + CASE WHEN e.bill_of_lading_id IS NULL THEN 0 ELSE 1 END) AS docs,"
                + " ec.expiry_date AS certificado_validade, e.freight_cost, e.currency, e.updated_at"
                + " FROM embarque e"
                + " LEFT JOIN porto po ON po.id = e.porto_origem_id AND po.organization_id = e.organization_id"
                + " LEFT JOIN porto_referencia pro ON pro.codigo = po.porto_referencia_id"
                + " LEFT JOIN porto pd ON pd.id = e.porto_destino_id AND pd.organization_id = e.organization_id"
                + " LEFT JOIN porto_referencia prd ON prd.codigo = pd.porto_referencia_id"
                + " LEFT JOIN porto pt ON pt.id = e.transshipment_port_id AND pt.organization_id = e.organization_id"
                + " LEFT JOIN porto_referencia prt ON prt.codigo = pt.porto_referencia_id"
                + " LEFT JOIN export_certificate ec ON ec.id = e.certificate_id"
                + " AND ec.organization_id = e.organization_id"
                + " WHERE e.organization_id = ? AND e.transportadora_id = ?"
                + " ORDER BY e.updated_at DESC, e.id DESC",
                (rs, i) -> new EmbarqueLigadoLinha(
                        rs.getObject("id", UUID.class), rs.getString("shipment_number"),
                        rs.getString("origem_nome"), rs.getString("origem_pais"),
                        rs.getObject("porto_destino_id", UUID.class), rs.getString("destino_nome"),
                        rs.getString("destino_pais"), rs.getString("transb_nome"), rs.getString("transb_pais"),
                        rs.getString("modal"), rs.getBigDecimal("quantity"), rs.getString("unit"),
                        rs.getObject("etd", LocalDate.class), rs.getObject("eta", LocalDate.class),
                        rs.getObject("ata", LocalDate.class), ShipmentStatus.valueOf(rs.getString("status")),
                        rs.getInt("docs"), rs.getObject("certificado_validade", LocalDate.class),
                        rs.getBigDecimal("freight_cost"), rs.getString("currency"), instant(rs, "updated_at")),
                org, transportadoraId);
    }

    private static Instant instant(ResultSet rs, String col) throws SQLException {
        OffsetDateTime v = rs.getObject(col, OffsetDateTime.class);
        return v == null ? null : v.toInstant();
    }
}
