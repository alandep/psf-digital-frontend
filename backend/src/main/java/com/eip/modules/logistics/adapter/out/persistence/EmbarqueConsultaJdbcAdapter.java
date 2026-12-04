package com.eip.modules.logistics.adapter.out.persistence;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import com.eip.modules.logistics.domain.model.ShipmentStatus;
import com.eip.modules.logistics.domain.port.out.EmbarqueConsultaPort;

/**
 * Adapter JDBC das consultas da lista de embarques. Executa na transacao do chamador, onde o
 * filtro de tenant (RLS FORCE) ja foi aplicado; o {@code organization_id} tambem e filtrado
 * explicitamente. Todos os valores entram como parametros (sem concatenacao).
 */
@Repository
class EmbarqueConsultaJdbcAdapter implements EmbarqueConsultaPort {

    private static final String SELECT_EMBARQUE = "SELECT e.id, e.shipment_number, e.export_id,"
            + " e.exporter_id, ex.name AS exporter_name, e.importer_id, im.name AS importer_name,"
            + " e.commodity_id, COALESCE(NULLIF(e.commodity, ''), p.name, p.description) AS commodity,"
            + " e.quantity, e.unit, e.incoterm, e.modal,"
            + " e.navio_id, n.name AS navio_nome, n.imo AS navio_imo,"
            + " e.transportadora_id, COALESCE(NULLIF(e.shipping_company, ''), t.name) AS shipping_company,"
            + " e.booking_number, e.bill_of_lading_id, e.freight_type,"
            + " e.porto_origem_id, po.name AS porto_origem_nome,"
            + " e.porto_destino_id, pd.name AS porto_destino_nome,"
            + " e.transshipment_port_id, e.route_description,"
            + " e.etd, e.eta, e.ata, e.tracking_url, e.status,"
            + " e.due_id, e.re_id, e.invoice_id, e.packing_list_id, e.certificate_id,"
            + " ec.expiry_date AS certificado_validade,"
            + " e.freight_cost, e.insurance_cost, e.port_charges, e.currency,"
            + " e.created_by, e.updated_by, e.created_at, e.updated_at, e.version"
            + " FROM embarque e"
            + " LEFT JOIN customer ex ON ex.id = e.exporter_id AND ex.organization_id = e.organization_id"
            + " LEFT JOIN customer im ON im.id = e.importer_id AND im.organization_id = e.organization_id"
            + " LEFT JOIN product p ON p.id = e.commodity_id AND p.organization_id = e.organization_id"
            + " LEFT JOIN navio n ON n.id = e.navio_id AND n.organization_id = e.organization_id"
            + " LEFT JOIN transportadora t ON t.id = e.transportadora_id AND t.organization_id = e.organization_id"
            + " LEFT JOIN porto po ON po.id = e.porto_origem_id AND po.organization_id = e.organization_id"
            + " LEFT JOIN porto pd ON pd.id = e.porto_destino_id AND pd.organization_id = e.organization_id"
            + " LEFT JOIN export_certificate ec ON ec.id = e.certificate_id"
            + " AND ec.organization_id = e.organization_id";

    private final JdbcTemplate jdbc;

    EmbarqueConsultaJdbcAdapter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<EmbarqueLinha> buscar(UUID org, FiltroBase f) {
        StringBuilder sql = new StringBuilder(SELECT_EMBARQUE).append(" WHERE e.organization_id = ?");
        List<Object> args = new ArrayList<>();
        args.add(org);
        if (f.shipmentStatus() != null) {
            sql.append(" AND e.status = ?");
            args.add(f.shipmentStatus().name());
        }
        if (f.exportadorId() != null) {
            sql.append(" AND e.exporter_id = ?");
            args.add(f.exportadorId());
        }
        if (f.commodityId() != null) {
            sql.append(" AND e.commodity_id = ?");
            args.add(f.commodityId());
        }
        if (f.portoOrigemId() != null) {
            sql.append(" AND e.porto_origem_id = ?");
            args.add(f.portoOrigemId());
        }
        if (f.portoDestinoId() != null) {
            sql.append(" AND e.porto_destino_id = ?");
            args.add(f.portoDestinoId());
        }
        if (f.etdInicio() != null) {
            sql.append(" AND e.etd >= ?");
            args.add(java.sql.Date.valueOf(f.etdInicio()));
        }
        if (f.etdFim() != null) {
            sql.append(" AND e.etd <= ?");
            args.add(java.sql.Date.valueOf(f.etdFim()));
        }
        sql.append(" ORDER BY e.updated_at DESC, e.id DESC");
        return jdbc.query(sql.toString(), (rs, i) -> linha(rs), args.toArray());
    }

    @Override
    public java.util.Optional<EmbarqueLinha> porId(UUID org, UUID id) {
        List<EmbarqueLinha> rows = jdbc.query(SELECT_EMBARQUE + " WHERE e.organization_id = ? AND e.id = ?",
                (rs, i) -> linha(rs), org, id);
        return rows.stream().findFirst();
    }

    private static EmbarqueLinha linha(ResultSet rs) throws SQLException {
        return new EmbarqueLinha(
                uuid(rs, "id"), rs.getString("shipment_number"), uuid(rs, "export_id"),
                uuid(rs, "exporter_id"), rs.getString("exporter_name"),
                uuid(rs, "importer_id"), rs.getString("importer_name"),
                uuid(rs, "commodity_id"), rs.getString("commodity"),
                rs.getBigDecimal("quantity"), rs.getString("unit"), rs.getString("incoterm"),
                rs.getString("modal"),
                uuid(rs, "navio_id"), rs.getString("navio_nome"), rs.getString("navio_imo"),
                uuid(rs, "transportadora_id"), rs.getString("shipping_company"),
                rs.getString("booking_number"), uuid(rs, "bill_of_lading_id"), rs.getString("freight_type"),
                uuid(rs, "porto_origem_id"), rs.getString("porto_origem_nome"),
                uuid(rs, "porto_destino_id"), rs.getString("porto_destino_nome"),
                uuid(rs, "transshipment_port_id"), rs.getString("route_description"),
                date(rs, "etd"), date(rs, "eta"), date(rs, "ata"),
                rs.getString("tracking_url"), ShipmentStatus.valueOf(rs.getString("status")),
                uuid(rs, "due_id"), uuid(rs, "re_id"), uuid(rs, "invoice_id"),
                uuid(rs, "packing_list_id"), uuid(rs, "certificate_id"),
                date(rs, "certificado_validade"),
                rs.getBigDecimal("freight_cost"), rs.getBigDecimal("insurance_cost"),
                rs.getBigDecimal("port_charges"), rs.getString("currency"),
                uuid(rs, "created_by"), uuid(rs, "updated_by"),
                rs.getObject("created_at", OffsetDateTime.class),
                rs.getObject("updated_at", OffsetDateTime.class),
                rs.getLong("version"));
    }

    @Override
    public Map<UUID, List<ContainerLinha>> containersDe(UUID org, Collection<UUID> embarqueIds) {
        Map<UUID, List<ContainerLinha>> result = new HashMap<>();
        if (embarqueIds == null || embarqueIds.isEmpty()) {
            return result;
        }
        String marks = String.join(",", java.util.Collections.nCopies(embarqueIds.size(), "?"));
        List<Object> args = new ArrayList<>();
        args.add(org);
        args.addAll(embarqueIds);
        List<ContainerLinha> rows = jdbc.query("SELECT id, embarque_id, numero, tipo, seal_number, tara,"
                + " gross_weight, net_weight, stuffing_date FROM container"
                + " WHERE organization_id = ? AND embarque_id IN (" + marks + ")"
                + " ORDER BY created_at, id",
                (rs, i) -> new ContainerLinha(uuid(rs, "id"), uuid(rs, "embarque_id"), rs.getString("numero"),
                        rs.getString("tipo"), rs.getString("seal_number"), rs.getBigDecimal("tara"),
                        rs.getBigDecimal("gross_weight"), rs.getBigDecimal("net_weight"),
                        date(rs, "stuffing_date")),
                args.toArray());
        for (ContainerLinha c : rows) {
            result.computeIfAbsent(c.embarqueId(), k -> new ArrayList<>()).add(c);
        }
        return result;
    }

    @Override
    public Map<UUID, Double> taxaAtrasoPorTransportadora(UUID org) {
        return taxas("transportadora_id", org);
    }

    @Override
    public Map<UUID, Double> taxaAtrasoPorPortoDestino(UUID org) {
        return taxas("porto_destino_id", org);
    }

    /** {@code coluna} e uma constante interna (nunca entrada do usuario). */
    private Map<UUID, Double> taxas(String coluna, UUID org) {
        Map<UUID, Double> result = new HashMap<>();
        jdbc.query("SELECT " + coluna + " AS chave,"
                + " AVG(CASE WHEN ata > eta THEN 1.0 ELSE 0.0 END) AS taxa"
                + " FROM embarque WHERE organization_id = ? AND status = 'ENTREGUE'"
                + " AND ata IS NOT NULL AND eta IS NOT NULL AND " + coluna + " IS NOT NULL"
                + " GROUP BY " + coluna,
                rs -> {
                    result.put(uuid(rs, "chave"), rs.getDouble("taxa"));
                }, org);
        return result;
    }

    @Override
    public List<Opcao> clientes(UUID org) {
        return opcoes("SELECT id, name AS nome FROM customer WHERE organization_id = ? ORDER BY name, id", org);
    }

    @Override
    public List<Opcao> commodities(UUID org) {
        return opcoes("SELECT id, COALESCE(NULLIF(name, ''), description) AS nome FROM product"
                + " WHERE organization_id = ? ORDER BY 2, id", org);
    }

    @Override
    public List<Opcao> portos(UUID org) {
        return opcoes("SELECT id, name AS nome FROM porto WHERE organization_id = ? ORDER BY name, id", org);
    }

    @Override
    public List<Opcao> navios(UUID org) {
        return opcoes("SELECT id, name AS nome FROM navio WHERE organization_id = ? ORDER BY name, id", org);
    }

    @Override
    public List<Opcao> transportadoras(UUID org) {
        return opcoes("SELECT id, name AS nome FROM transportadora WHERE organization_id = ?"
                + " ORDER BY name, id", org);
    }

    @Override
    public List<Opcao> contratos(UUID org) {
        return opcoes("SELECT id, reference AS nome FROM export WHERE organization_id = ?"
                + " AND reference IS NOT NULL ORDER BY reference, id", org);
    }

    private List<Opcao> opcoes(String sql, UUID org) {
        return jdbc.query(sql, (rs, i) -> new Opcao(uuid(rs, "id"), rs.getString("nome")), org);
    }

    private static UUID uuid(ResultSet rs, String col) throws SQLException {
        return rs.getObject(col, UUID.class);
    }

    private static LocalDate date(ResultSet rs, String col) throws SQLException {
        return rs.getObject(col, LocalDate.class);
    }
}
