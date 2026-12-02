package com.eip.modules.customs.adapter.out.persistence;

import java.sql.Array;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.eip.modules.customs.domain.model.BlModel.BillOfLading;
import com.eip.modules.customs.domain.model.BlModel.Document;
import com.eip.modules.customs.domain.model.BlModel.Event;
import com.eip.modules.customs.domain.model.BlModel.Filter;
import com.eip.modules.customs.domain.model.BlModel.Header;
import com.eip.modules.customs.domain.model.BlModel.InvoiceFacts;
import com.eip.modules.customs.domain.model.BlStatus;
import com.eip.modules.customs.domain.model.BlType;
import com.eip.modules.customs.domain.port.out.BlPort.Named;
import com.eip.modules.customs.domain.port.out.BlPort.RegistryKind;
import com.eip.modules.customs.domain.port.out.BlPort;

/**
 * JDBC adapter do Bill of Lading. Cada operacao roda em {@link #inTenant} (RLS FORCE). Le {@code customer},
 * {@code navio}, {@code transportadora}, {@code export}, {@code commercial_invoice}, {@code packing_list},
 * {@code due_declaration}, {@code embarque}, {@code porto_referencia}, {@code porto}, {@code legal_entity} e
 * {@code app_user} por SQL proprio.
 */
@Repository
class BlJdbcAdapter implements BlPort {

    private static final String SELECT = "SELECT b.*, i.invoice_number AS invoice_number,"
            + " x.reference AS export_ref, COALESCE(NULLIF(d.numero_oficial, ''), d.reference) AS due_number,"
            + " u.name AS created_by_name FROM bill_of_lading b"
            + " LEFT JOIN commercial_invoice i ON i.id = b.invoice_id"
            + " LEFT JOIN due_declaration d ON d.id = b.due_id"
            + " LEFT JOIN export x ON x.id = b.export_id LEFT JOIN app_user u ON u.id = b.created_by";

    private static final String COLS = "bl_number, type, status, shipper, consignee_id, consignee, notify_party_id,"
            + " notify_party, vessel_id, vessel, voyage, carrier_id, port_loading, port_discharge, place_delivery,"
            + " containers, description, gross_weight_kg, measurement_m3, freight_terms, issue_date,"
            + " shipped_on_board, export_id, invoice_id, due_id, embarque_id, observations";

    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;

    BlJdbcAdapter(JdbcTemplate jdbc, PlatformTransactionManager txManager) {
        this.jdbc = jdbc;
        this.tx = new TransactionTemplate(txManager);
    }

    @Override
    public <T> T inTenant(UUID organizationId, Supplier<T> work) {
        return tx.execute(status -> {
            jdbc.queryForObject("select set_config('app.current_organization', ?, true)", String.class,
                    organizationId.toString());
            return work.get();
        });
    }

    @Override
    public List<BillOfLading> search(UUID org, Filter f) {
        StringBuilder sql = new StringBuilder(SELECT).append(" WHERE b.organization_id = ?");
        List<Object> args = new ArrayList<>();
        args.add(org);
        if (has(f.type())) {
            sql.append(" AND b.type = ?");
            args.add(f.type().trim().toUpperCase());
        }
        if (has(f.status())) {
            sql.append(" AND b.status = ?");
            args.add(f.status().trim().toUpperCase());
        }
        if (f.from() != null) {
            sql.append(" AND b.issue_date >= ?");
            args.add(java.sql.Date.valueOf(f.from()));
        }
        if (f.to() != null) {
            sql.append(" AND b.issue_date <= ?");
            args.add(java.sql.Date.valueOf(f.to()));
        }
        if (has(f.q())) {
            sql.append(" AND (b.bl_number ILIKE ? OR b.shipper ILIKE ? OR b.consignee ILIKE ? OR b.vessel ILIKE ?)");
            String like = "%" + f.q().trim() + "%";
            for (int k = 0; k < 4; k++) {
                args.add(like);
            }
        }
        sql.append(" ORDER BY b.created_at DESC");
        return jdbc.query(sql.toString(), (rs, i) -> bl(rs), args.toArray());
    }

    @Override
    public Optional<BillOfLading> find(UUID org, UUID id) {
        return jdbc.query(SELECT + " WHERE b.id = ? AND b.organization_id = ?", (rs, i) -> bl(rs), id, org)
                .stream().findFirst();
    }

    @Override
    public BillOfLading insert(UUID org, UUID userId, Header h, BlStatus status) {
        UUID id = UUID.randomUUID();
        String number = has(h.number()) ? h.number().trim() : nextNumber(org);
        exec("INSERT INTO bill_of_lading (id, organization_id, created_by, " + COLS + ") VALUES ("
                + "?, ".repeat(29) + "?)", id, org, userId,
                number, h.type().name(), status.name(), h.shipper(), h.consigneeId(), h.consignee(),
                h.notifyPartyId(), h.notifyParty(), h.vesselId(), h.vessel(), h.voyage(), h.carrierId(),
                h.portLoading(), h.portDischarge(), h.placeDelivery(), array(h.containers()), h.description(),
                h.grossWeight(), h.measurement(), h.freightTerms(), date(h.issueDate()), date(h.shippedOnBoard()),
                h.exportId(), h.invoiceId(), h.dueId(), h.embarqueId(), h.observations());
        return find(org, id).orElseThrow();
    }

    private String nextNumber(UUID org) {
        int year = java.time.Year.now().getValue();
        Long n = jdbc.queryForObject("INSERT INTO bill_of_lading_number_sequence (organization_id, year, last_value)"
                + " VALUES (?, ?, 1) ON CONFLICT (organization_id, year) DO UPDATE SET last_value ="
                + " bill_of_lading_number_sequence.last_value + 1 RETURNING last_value", Long.class, org, year);
        return String.format("BL-%d-%05d", year, n);
    }

    @Override
    public boolean update(UUID org, UUID id, Header h, long expectedVersion) {
        return exec("UPDATE bill_of_lading SET bl_number = COALESCE(NULLIF(?, ''), bl_number), type = ?,"
                + " shipper = ?, consignee_id = ?, consignee = ?, notify_party_id = ?, notify_party = ?,"
                + " vessel_id = ?, vessel = ?, voyage = ?, carrier_id = ?, port_loading = ?, port_discharge = ?,"
                + " place_delivery = ?, containers = ?, description = ?, gross_weight_kg = ?, measurement_m3 = ?,"
                + " freight_terms = ?, issue_date = ?, shipped_on_board = ?, export_id = ?, invoice_id = ?,"
                + " due_id = ?, embarque_id = ?, observations = ?, updated_at = now(), version = version + 1"
                + " WHERE id = ? AND organization_id = ? AND version = ?", h.number() == null ? "" : h.number(),
                h.type().name(), h.shipper(), h.consigneeId(), h.consignee(), h.notifyPartyId(), h.notifyParty(),
                h.vesselId(), h.vessel(), h.voyage(), h.carrierId(), h.portLoading(), h.portDischarge(),
                h.placeDelivery(), array(h.containers()), h.description(), h.grossWeight(), h.measurement(),
                h.freightTerms(), date(h.issueDate()), date(h.shippedOnBoard()), h.exportId(), h.invoiceId(),
                h.dueId(), h.embarqueId(), h.observations(), id, org, expectedVersion) > 0;
    }

    @Override
    public void setStatus(UUID org, UUID id, BlStatus status) {
        jdbc.update("UPDATE bill_of_lading SET status = ?, updated_at = now(), version = version + 1"
                + " WHERE id = ? AND organization_id = ?", status.name(), id, org);
    }

    @Override
    public void saveScore(UUID org, UUID id, int score) {
        jdbc.update("UPDATE bill_of_lading SET compliance_score = ? WHERE id = ? AND organization_id = ?", score, id,
                org);
    }

    // ------------------------------------------------------------ documentos e eventos

    @Override
    public List<Document> documents(UUID org, UUID id) {
        return jdbc.query("SELECT id, bill_of_lading_id, kind, document_type, document_number, status, storage_key,"
                + " mime_type, size_bytes, file_name, ocr_summary::text AS ocr, created_at"
                + " FROM bill_of_lading_document WHERE bill_of_lading_id = ? AND organization_id = ?"
                + " ORDER BY created_at", (rs, i) -> new Document(rs.getObject("id", UUID.class),
                        rs.getObject("bill_of_lading_id", UUID.class), rs.getString("kind"),
                        rs.getString("document_type"), rs.getString("document_number"), rs.getString("status"),
                        rs.getString("storage_key"), rs.getString("mime_type"),
                        rs.getObject("size_bytes", Long.class), rs.getString("file_name"), rs.getString("ocr"),
                        rs.getObject("created_at", OffsetDateTime.class)), id, org);
    }

    @Override
    public List<Event> events(UUID org, UUID id) {
        return jdbc.query("SELECT id, event, details, origin, user_name, created_at FROM bill_of_lading_event"
                + " WHERE bill_of_lading_id = ? AND organization_id = ? ORDER BY created_at DESC, id",
                (rs, i) -> new Event(rs.getObject("id", UUID.class), rs.getString("event"),
                        rs.getString("details"), rs.getString("origin"), rs.getString("user_name"),
                        rs.getObject("created_at", OffsetDateTime.class)), id, org);
    }

    @Override
    public void addEvent(UUID org, UUID id, UUID userId, String event, String details) {
        jdbc.update("INSERT INTO bill_of_lading_event (id, bill_of_lading_id, organization_id, event, details,"
                + " user_id, user_name, created_at) VALUES (?, ?, ?, ?, ?, ?, (SELECT name FROM app_user"
                + " WHERE id = ?), clock_timestamp())", UUID.randomUUID(), id, org, event, details, userId, userId);
    }

    @Override
    public Document addFile(UUID org, UUID id, String storageKey, String mime, long size, String fileName,
            String ocrSummaryJson) {
        UUID docId = UUID.randomUUID();
        jdbc.update("INSERT INTO bill_of_lading_document (id, bill_of_lading_id, organization_id, kind,"
                + " document_type, status, storage_key, mime_type, size_bytes, file_name, ocr_summary) VALUES"
                + " (?, ?, ?, 'ARQUIVO', 'BILL_OF_LADING', 'valid', ?, ?, ?, ?, ?::jsonb)", docId, id, org,
                storageKey, mime, size, fileName, ocrSummaryJson);
        return documents(org, id).stream().filter(d -> d.id().equals(docId)).findFirst().orElseThrow();
    }

    @Override
    public void updateOcrSummary(UUID org, UUID docId, String ocrSummaryJson) {
        jdbc.update("UPDATE bill_of_lading_document SET ocr_summary = ?::jsonb WHERE id = ? AND organization_id = ?",
                ocrSummaryJson, docId, org);
    }

    @Override
    public void addEvent(UUID org, UUID id, UUID userId, String event, String details, String origin) {
        jdbc.update("INSERT INTO bill_of_lading_event (id, bill_of_lading_id, organization_id, event, details,"
                + " origin, user_id, user_name, created_at) VALUES (?, ?, ?, ?, ?, ?, ?, (SELECT name FROM app_user"
                + " WHERE id = ?), clock_timestamp())", UUID.randomUUID(), id, org, event, details, origin, userId,
                userId);
    }

    @Override
    public Optional<String[]> insight(UUID org, UUID id) {
        return jdbc.query("SELECT payload::text, input_hash, model, generated_at::text FROM bill_of_lading_ai_insight"
                + " WHERE bill_of_lading_id = ? AND organization_id = ?", (rs, i) -> new String[] {rs.getString(1),
                        rs.getString(2), rs.getString(3), rs.getString(4)}, id, org).stream().findFirst();
    }

    @Override
    public void saveInsight(UUID org, UUID id, String payloadJson, String inputHash, String model) {
        jdbc.update("INSERT INTO bill_of_lading_ai_insight (bill_of_lading_id, organization_id, payload, input_hash,"
                + " model, generated_at) VALUES (?, ?, ?::jsonb, ?, ?, now()) ON CONFLICT (bill_of_lading_id)"
                + " DO UPDATE SET payload = EXCLUDED.payload, input_hash = EXCLUDED.input_hash,"
                + " model = EXCLUDED.model, generated_at = now()", id, org, payloadJson, inputHash, model);
    }

    @Override
    public List<Named> registry(UUID org, RegistryKind kind) {
        return switch (kind) {
            case CUSTOMER -> named("SELECT id, name FROM customer WHERE organization_id = ? AND name IS NOT NULL",
                    org);
            case LEGAL_ENTITY -> named("SELECT id, razao_social FROM legal_entity WHERE organization_id = ?"
                    + " AND razao_social IS NOT NULL", org);
            case VESSEL -> named("SELECT id, name FROM navio WHERE organization_id = ? AND name IS NOT NULL", org);
            case PORT -> {
                List<Named> out = new ArrayList<>(named("SELECT NULL::uuid, nome FROM porto_referencia WHERE ativo"
                        + " AND nome IS NOT NULL"));
                out.addAll(named("SELECT NULL::uuid, name FROM porto WHERE organization_id = ? AND name IS NOT NULL", org));
                yield out;
            }
        };
    }

    private List<Named> named(String sql, Object... args) {
        return jdbc.query(sql, (rs, i) -> new Named(rs.getObject(1, UUID.class), rs.getString(2)), args);
    }

    // ------------------------------------------------------------ cadastros (somente leitura)

    @Override
    public Optional<String> customer(UUID org, UUID id) {
        return one("SELECT name FROM customer WHERE id = ? AND organization_id = ?", id, org);
    }

    @Override
    public Optional<String> vessel(UUID org, UUID id) {
        return one("SELECT name FROM navio WHERE id = ? AND organization_id = ?", id, org);
    }

    @Override
    public Optional<String> carrier(UUID org, UUID id) {
        return one("SELECT name FROM transportadora WHERE id = ? AND organization_id = ?", id, org);
    }

    @Override
    public Optional<String> exportRef(UUID org, UUID id) {
        return one("SELECT COALESCE(NULLIF(reference, ''), id::text) FROM export WHERE id = ?"
                + " AND organization_id = ?", id, org);
    }

    @Override
    public Optional<String> dueRef(UUID org, UUID id) {
        return one("SELECT COALESCE(NULLIF(numero_oficial, ''), reference) FROM due_declaration WHERE id = ?"
                + " AND organization_id = ?", id, org);
    }

    @Override
    public Optional<String> embarqueRef(UUID org, UUID id) {
        return one("SELECT COALESCE(NULLIF(reference, ''), id::text) FROM embarque WHERE id = ?"
                + " AND organization_id = ?", id, org);
    }

    @Override
    public Optional<String> defaultShipper(UUID org) {
        return one("SELECT razao_social FROM legal_entity WHERE organization_id = ? ORDER BY created_at LIMIT 1",
                org);
    }

    @Override
    public boolean portExists(UUID org, String name) {
        if (!has(name)) {
            return false;
        }
        String n = name.trim();
        String code = n;
        int open = n.lastIndexOf('(');
        if (open >= 0 && n.endsWith(")")) {
            code = n.substring(open + 1, n.length() - 1).trim();
            n = n.substring(0, open).trim();
        }
        return !jdbc.queryForList("SELECT 1 FROM porto_referencia WHERE ativo AND (lower(nome) = lower(?)"
                + " OR lower(codigo) = lower(?)) UNION ALL SELECT 1 FROM porto WHERE organization_id = ?"
                + " AND (lower(name) = lower(?) OR lower(code) = lower(?)) LIMIT 1", n, code, org, n, code)
                .isEmpty();
    }

    @Override
    public Optional<InvoiceFacts> invoiceFacts(UUID org, UUID invoiceId) {
        return jdbc.query("SELECT invoice_number, buyer_id, buyer_name, port_origin, port_destination, export_id,"
                + " due_id, (SELECT SUM(p.total_gross_weight) FROM packing_list p WHERE p.invoice_id ="
                + " commercial_invoice.id AND p.organization_id = commercial_invoice.organization_id) AS pack_weight"
                + " FROM commercial_invoice WHERE id = ? AND organization_id = ?",
                (rs, i) -> new InvoiceFacts(invoiceId, rs.getString("invoice_number"),
                        rs.getObject("buyer_id", UUID.class), rs.getString("buyer_name"),
                        rs.getString("port_origin"), rs.getString("port_destination"),
                        rs.getObject("export_id", UUID.class), rs.getObject("due_id", UUID.class),
                        rs.getBigDecimal("pack_weight")), invoiceId, org).stream().findFirst();
    }

    // ------------------------------------------------------------ helpers

    private Optional<String> one(String sql, Object... args) {
        return jdbc.query(sql, (rs, i) -> rs.getString(1), args).stream().findFirst();
    }

    /** UPDATE/INSERT com suporte a text[] (String[] vira array JDBC). */
    private int exec(String sql, Object... args) {
        return jdbc.update(con -> {
            PreparedStatement ps = con.prepareStatement(sql);
            for (int i = 0; i < args.length; i++) {
                Object a = args[i];
                if (a instanceof String[] arr) {
                    Array sqlArray = con.createArrayOf("text", arr);
                    ps.setArray(i + 1, sqlArray);
                } else {
                    ps.setObject(i + 1, a);
                }
            }
            return ps;
        });
    }

    private static String[] array(List<String> l) {
        return l == null ? new String[0] : l.toArray(new String[0]);
    }

    private static BillOfLading bl(ResultSet rs) throws SQLException {
        Array arr = rs.getArray("containers");
        List<String> containers = arr == null ? List.of() : Arrays.asList((String[]) arr.getArray());
        return new BillOfLading(rs.getObject("id", UUID.class), rs.getObject("organization_id", UUID.class),
                rs.getString("bl_number"), BlType.valueOf(rs.getString("type")),
                BlStatus.valueOf(rs.getString("status")), rs.getString("shipper"),
                rs.getObject("consignee_id", UUID.class), rs.getString("consignee"),
                rs.getObject("notify_party_id", UUID.class), rs.getString("notify_party"),
                rs.getObject("vessel_id", UUID.class), rs.getString("vessel"), rs.getString("voyage"),
                rs.getObject("carrier_id", UUID.class), rs.getString("port_loading"),
                rs.getString("port_discharge"), rs.getString("place_delivery"), containers,
                rs.getString("description"), rs.getBigDecimal("gross_weight_kg"),
                rs.getBigDecimal("measurement_m3"), rs.getString("freight_terms"),
                rs.getObject("issue_date", LocalDate.class), rs.getObject("shipped_on_board", LocalDate.class),
                rs.getObject("export_id", UUID.class), rs.getString("export_ref"),
                rs.getObject("invoice_id", UUID.class), rs.getString("invoice_number"),
                rs.getObject("due_id", UUID.class), rs.getString("due_number"),
                rs.getObject("embarque_id", UUID.class), rs.getString("observations"), rs.getInt("compliance_score"), rs.getObject("created_by", UUID.class),
                rs.getString("created_by_name"), rs.getObject("created_at", OffsetDateTime.class),
                rs.getObject("updated_at", OffsetDateTime.class), rs.getLong("version"));
    }

    private static java.sql.Date date(LocalDate d) {
        return d == null ? null : java.sql.Date.valueOf(d);
    }

    private static boolean has(String s) {
        return s != null && !s.isBlank();
    }
}
