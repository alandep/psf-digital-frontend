package com.eip.modules.logistics.adapter.out.persistence;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import com.eip.modules.logistics.domain.model.ShipmentStatus;
import com.eip.modules.logistics.domain.port.out.PortoConsultaPort;

/**
 * Adapter JDBC das consultas da tela de portos. Executa na transacao do chamador (RLS FORCE ja
 * aplicado); o {@code organization_id} tambem e filtrado explicitamente. Valores so como
 * parametros.
 */
@Repository
class PortoConsultaJdbcAdapter implements PortoConsultaPort {

    private static final String SELECT_PORTO = "SELECT p.id, p.porto_referencia_id,"
            + " COALESCE(pr.nome, p.name) AS name,"
            + " COALESCE(pr.codigo, p.unlocode, p.code) AS unlocode,"
            + " COALESCE(pr.pais, NULLIF(p.country, '')) AS country,"
            + " p.city, p.latitude, p.longitude, p.type, p.operator, p.annual_capacity,"
            + " p.operational_status, p.operating_hours, p.berths_count, p.max_draft,"
            + " p.storage_capacity, p.container_yard_capacity, p.daily_throughput,"
            + " COALESCE(cardinality(p.modals_served), 0) AS modals_count,"
            + " COALESCE(cardinality(p.customs_services), 0) AS customs_count,"
            + " p.updated_at"
            + " FROM porto p"
            + " LEFT JOIN porto_referencia pr ON pr.codigo = p.porto_referencia_id"
            + " WHERE p.organization_id = ?";

    /** Campos extras do detalhe; {@code version} le a coluna se existir (0 enquanto nao existir). */
    private static final String SELECT_PORTO_CADASTRO = SELECT_PORTO.replace("p.updated_at FROM",
            "p.updated_at, p.silos_count, p.warehouses_count, p.equipment::text AS equipment_json,"
            + " p.modals_served AS modals_arr, p.customs_services AS customs_arr,"
            + " p.version AS version FROM");

    private static final com.fasterxml.jackson.databind.ObjectMapper JSON =
            new com.fasterxml.jackson.databind.ObjectMapper();

    private final JdbcTemplate jdbc;

    PortoConsultaJdbcAdapter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<PortoLinha> portos(UUID org) {
        return jdbc.query(SELECT_PORTO, (rs, i) -> new PortoLinha(
                uuid(rs, "id"), rs.getString("porto_referencia_id"), rs.getString("name"),
                rs.getString("unlocode"), rs.getString("country"), rs.getString("city"),
                rs.getBigDecimal("latitude"), rs.getBigDecimal("longitude"), rs.getString("type"),
                rs.getString("operator"), longOrNull(rs, "annual_capacity"),
                rs.getString("operational_status"), rs.getString("operating_hours"),
                intOrNull(rs, "berths_count"), rs.getBigDecimal("max_draft"),
                longOrNull(rs, "storage_capacity"), intOrNull(rs, "container_yard_capacity"),
                intOrNull(rs, "daily_throughput"), rs.getInt("modals_count"), rs.getInt("customs_count"),
                instant(rs, "updated_at")), org);
    }

    @Override
    public Optional<PortoCadastro> cadastro(UUID org, UUID portoId) {
        List<PortoCadastro> rows = jdbc.query(SELECT_PORTO_CADASTRO + " AND p.id = ?", (rs, i) -> {
            return new PortoCadastro(linha(rs), intOrNull(rs, "silos_count"),
                    intOrNull(rs, "warehouses_count"), jsonList(rs.getString("equipment_json")),
                    textArray(rs, "modals_arr"), textArray(rs, "customs_arr"), rs.getLong("version"));
        }, org, portoId);
        return rows.stream().findFirst();
    }

    @Override
    public List<EmbarqueDoPortoLinha> embarquesDoPorto(UUID org, UUID portoId) {
        return jdbc.query("SELECT e.id, e.shipment_number, e.booking_number, n.name AS navio_nome,"
                + " ARRAY(SELECT c.numero FROM container c WHERE c.embarque_id = e.id"
                + " AND c.organization_id = e.organization_id ORDER BY c.created_at, c.id) AS containers,"
                + " e.porto_origem_id, COALESCE(pro.nome, po.name) AS porto_origem_nome,"
                + " e.porto_destino_id, COALESCE(prd.nome, pd.name) AS porto_destino_nome,"
                + " e.transshipment_port_id, e.transportadora_id, e.status, e.etd, e.eta, e.ata,"
                + " e.freight_cost, e.insurance_cost, e.port_charges, e.currency,"
                + " e.due_id, e.re_id, e.invoice_id, e.packing_list_id, e.bill_of_lading_id, e.certificate_id"
                + " FROM embarque e"
                + " LEFT JOIN navio n ON n.id = e.navio_id AND n.organization_id = e.organization_id"
                + " LEFT JOIN porto po ON po.id = e.porto_origem_id AND po.organization_id = e.organization_id"
                + " LEFT JOIN porto_referencia pro ON pro.codigo = po.porto_referencia_id"
                + " LEFT JOIN porto pd ON pd.id = e.porto_destino_id AND pd.organization_id = e.organization_id"
                + " LEFT JOIN porto_referencia prd ON prd.codigo = pd.porto_referencia_id"
                + " WHERE e.organization_id = ?"
                + " AND (e.porto_origem_id = ? OR e.porto_destino_id = ? OR e.transshipment_port_id = ?)"
                + " ORDER BY e.id",
                (rs, i) -> new EmbarqueDoPortoLinha(
                        uuid(rs, "id"), rs.getString("shipment_number"), rs.getString("booking_number"),
                        rs.getString("navio_nome"), textArray(rs, "containers"),
                        uuid(rs, "porto_origem_id"), rs.getString("porto_origem_nome"),
                        uuid(rs, "porto_destino_id"), rs.getString("porto_destino_nome"),
                        uuid(rs, "transshipment_port_id"), uuid(rs, "transportadora_id"),
                        ShipmentStatus.valueOf(rs.getString("status")),
                        rs.getObject("etd", LocalDate.class), rs.getObject("eta", LocalDate.class),
                        rs.getObject("ata", LocalDate.class),
                        rs.getBigDecimal("freight_cost"), rs.getBigDecimal("insurance_cost"),
                        rs.getBigDecimal("port_charges"), rs.getString("currency"),
                        uuid(rs, "due_id"), uuid(rs, "re_id"), uuid(rs, "invoice_id"),
                        uuid(rs, "packing_list_id"), uuid(rs, "bill_of_lading_id"),
                        uuid(rs, "certificate_id")),
                org, portoId, portoId, portoId);
    }

    private static PortoLinha linha(ResultSet rs) throws SQLException {
        return new PortoLinha(
                uuid(rs, "id"), rs.getString("porto_referencia_id"), rs.getString("name"),
                rs.getString("unlocode"), rs.getString("country"), rs.getString("city"),
                rs.getBigDecimal("latitude"), rs.getBigDecimal("longitude"), rs.getString("type"),
                rs.getString("operator"), longOrNull(rs, "annual_capacity"),
                rs.getString("operational_status"), rs.getString("operating_hours"),
                intOrNull(rs, "berths_count"), rs.getBigDecimal("max_draft"),
                longOrNull(rs, "storage_capacity"), intOrNull(rs, "container_yard_capacity"),
                intOrNull(rs, "daily_throughput"), rs.getInt("modals_count"), rs.getInt("customs_count"),
                instant(rs, "updated_at"));
    }

    private static List<String> textArray(ResultSet rs, String col) throws SQLException {
        java.sql.Array a = rs.getArray(col);
        if (a == null) {
            return List.of();
        }
        Object[] values = (Object[]) a.getArray();
        List<String> out = new java.util.ArrayList<>();
        for (Object v : values) {
            if (v != null) {
                out.add(v.toString());
            }
        }
        return List.copyOf(out);
    }

    /** {@code equipment} e jsonb; aceita lista de textos, ignora qualquer outra forma. */
    private static List<String> jsonList(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            com.fasterxml.jackson.databind.JsonNode n = JSON.readTree(json);
            if (!n.isArray()) {
                return List.of();
            }
            List<String> out = new java.util.ArrayList<>();
            n.forEach(x -> {
                if (x.isTextual() && !x.asText().isBlank()) {
                    out.add(x.asText());
                }
            });
            return List.copyOf(out);
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            return List.of();
        }
    }

    @Override
    public List<EmbarquePortoLinha> embarquesComPorto(UUID org) {
        return jdbc.query("SELECT id, porto_origem_id, porto_destino_id, transshipment_port_id,"
                + " status, eta, ata FROM embarque WHERE organization_id = ?"
                + " AND (porto_origem_id IS NOT NULL OR porto_destino_id IS NOT NULL"
                + " OR transshipment_port_id IS NOT NULL)",
                (rs, i) -> new EmbarquePortoLinha(
                        uuid(rs, "id"), uuid(rs, "porto_origem_id"), uuid(rs, "porto_destino_id"),
                        uuid(rs, "transshipment_port_id"), ShipmentStatus.valueOf(rs.getString("status")),
                        rs.getObject("eta", LocalDate.class), rs.getObject("ata", LocalDate.class)),
                org);
    }

    private static UUID uuid(ResultSet rs, String col) throws SQLException {
        return rs.getObject(col, UUID.class);
    }

    private static Integer intOrNull(ResultSet rs, String col) throws SQLException {
        int v = rs.getInt(col);
        return rs.wasNull() ? null : v;
    }

    private static Long longOrNull(ResultSet rs, String col) throws SQLException {
        long v = rs.getLong(col);
        return rs.wasNull() ? null : v;
    }

    private static java.time.Instant instant(ResultSet rs, String col) throws SQLException {
        Timestamp ts = rs.getTimestamp(col);
        return ts == null ? null : ts.toInstant();
    }
}
