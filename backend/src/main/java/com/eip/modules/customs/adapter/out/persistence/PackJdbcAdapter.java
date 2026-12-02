package com.eip.modules.customs.adapter.out.persistence;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.eip.modules.customs.domain.model.PackModel.Document;
import com.eip.modules.customs.domain.model.PackModel.Event;
import com.eip.modules.customs.domain.model.PackModel.Filter;
import com.eip.modules.customs.domain.model.PackModel.Header;
import com.eip.modules.customs.domain.model.PackModel.InvoiceFacts;
import com.eip.modules.customs.domain.model.PackModel.InvoiceLine;
import com.eip.modules.customs.domain.model.PackModel.InvoiceSeed;
import com.eip.modules.customs.domain.model.PackModel.Item;
import com.eip.modules.customs.domain.model.PackModel.Options;
import com.eip.modules.customs.domain.model.PackModel.PackingList;
import com.eip.modules.customs.domain.model.PackModel.Totals;
import com.eip.modules.customs.domain.model.PackStatus;
import com.eip.modules.customs.domain.port.out.PackPort;

/**
 * JDBC adapter da Packing List. Cada operacao roda em {@link #inTenant} (RLS FORCE). Le
 * {@code commercial_invoice}, {@code commercial_invoice_item}, {@code embarque}, {@code product},
 * {@code customer}, {@code country}, {@code legal_entity} e {@code app_user} por SQL proprio.
 */
@Repository
class PackJdbcAdapter implements PackPort {

    private static final String SELECT = "SELECT p.*, i.invoice_number AS invoice_number,"
            + " e.reference AS embarque_ref, u.name AS created_by_name FROM packing_list p"
            + " LEFT JOIN commercial_invoice i ON i.id = p.invoice_id"
            + " LEFT JOIN embarque e ON e.id = p.embarque_id LEFT JOIN app_user u ON u.id = p.created_by";

    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;

    PackJdbcAdapter(JdbcTemplate jdbc, PlatformTransactionManager txManager) {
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
    public List<PackingList> search(UUID org, Filter f) {
        StringBuilder sql = new StringBuilder(SELECT).append(" WHERE p.organization_id = ?");
        List<Object> args = new ArrayList<>();
        args.add(org);
        if (has(f.status())) {
            sql.append(" AND p.status = ?");
            args.add(f.status().trim().toUpperCase());
        }
        if (has(f.buyer())) {
            sql.append(" AND p.buyer_name ILIKE ?");
            args.add("%" + f.buyer().trim() + "%");
        }
        if (f.from() != null) {
            sql.append(" AND p.issue_date >= ?");
            args.add(java.sql.Date.valueOf(f.from()));
        }
        if (f.to() != null) {
            sql.append(" AND p.issue_date <= ?");
            args.add(java.sql.Date.valueOf(f.to()));
        }
        if (has(f.q())) {
            sql.append(" AND (p.packing_list_number ILIKE ? OR i.invoice_number ILIKE ? OR p.exporter_name ILIKE ?"
                    + " OR p.buyer_name ILIKE ?)");
            String like = "%" + f.q().trim() + "%";
            for (int k = 0; k < 4; k++) {
                args.add(like);
            }
        }
        sql.append(" ORDER BY p.created_at DESC");
        return jdbc.query(sql.toString(), (rs, i) -> packingList(rs), args.toArray());
    }

    @Override
    public Optional<PackingList> find(UUID org, UUID id) {
        return jdbc.query(SELECT + " WHERE p.id = ? AND p.organization_id = ?", (rs, i) -> packingList(rs), id, org)
                .stream().findFirst();
    }

    @Override
    public PackingList insert(UUID org, UUID userId, Header h, PackStatus status) {
        UUID id = UUID.randomUUID();
        String number = has(h.number()) ? h.number().trim() : nextNumber(org);
        jdbc.update("INSERT INTO packing_list (id, organization_id, packing_list_number, status, invoice_id,"
                + " exporter_name, exporter_cnpj, buyer_id, buyer_name, buyer_country, port_origin,"
                + " port_destination, issue_date, observations, created_by)"
                + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)", id, org, number, status.name(),
                h.invoiceId(), h.exporterName(), h.exporterCnpj(), h.buyerId(), h.buyerName(), h.buyerCountry(),
                h.portOrigin(), h.portDestination(), date(h.issueDate()), h.observations(), userId);
        return find(org, id).orElseThrow();
    }

    private String nextNumber(UUID org) {
        int year = java.time.Year.now().getValue();
        Long n = jdbc.queryForObject("INSERT INTO packing_list_number_sequence (organization_id, year, last_value)"
                + " VALUES (?, ?, 1) ON CONFLICT (organization_id, year) DO UPDATE SET last_value ="
                + " packing_list_number_sequence.last_value + 1 RETURNING last_value", Long.class, org, year);
        return String.format("PL-%d-%04d", year, n);
    }

    @Override
    public boolean update(UUID org, UUID id, Header h, PackStatus status, long expectedVersion) {
        return jdbc.update("UPDATE packing_list SET packing_list_number = COALESCE(NULLIF(?, ''), packing_list_number),"
                + " status = ?, invoice_id = ?, exporter_name = ?, exporter_cnpj = ?, buyer_id = ?, buyer_name = ?,"
                + " buyer_country = ?, port_origin = ?, port_destination = ?, issue_date = ?, observations = ?,"
                + " updated_at = now(), version = version + 1"
                + " WHERE id = ? AND organization_id = ? AND version = ?", h.number(), status.name(), h.invoiceId(),
                h.exporterName(), h.exporterCnpj(), h.buyerId(), h.buyerName(), h.buyerCountry(), h.portOrigin(),
                h.portDestination(), date(h.issueDate()), h.observations(), id, org, expectedVersion) > 0;
    }

    @Override
    public void setStatus(UUID org, UUID id, PackStatus status) {
        jdbc.update("UPDATE packing_list SET status = ?, updated_at = now(), version = version + 1"
                + " WHERE id = ? AND organization_id = ?", status.name(), id, org);
    }

    @Override
    public void setEmbarque(UUID org, UUID id, UUID embarqueId) {
        jdbc.update("UPDATE packing_list SET embarque_id = ?, updated_at = now()"
                + " WHERE id = ? AND organization_id = ?", embarqueId, id, org);
    }

    @Override
    public void saveTotals(UUID org, UUID id, Totals t, InvoiceFacts invoice, BigDecimal discrepancy,
            int completeness) {
        jdbc.update("UPDATE packing_list SET total_packages = ?, total_gross_weight = ?, total_net_weight = ?,"
                + " total_volume_m3 = ?, invoice_gross_weight = ?, invoice_net_weight = ?,"
                + " weight_discrepancy_percent = ?, completeness_score = ?, updated_at = now()"
                + " WHERE id = ? AND organization_id = ?", t.packages(), t.grossWeight(), t.netWeight(), t.volume(),
                invoice == null ? BigDecimal.ZERO : invoice.grossWeight(),
                invoice == null ? BigDecimal.ZERO : invoice.netWeight(), discrepancy, completeness, id, org);
    }

    @Override
    public Options options(UUID org) {
        return new Options(jdbc.query("SELECT DISTINCT buyer_name FROM packing_list WHERE organization_id = ?"
                + " AND buyer_name IS NOT NULL AND buyer_name <> '' ORDER BY 1", (rs, i) -> rs.getString(1), org));
    }

    // ------------------------------------------------------------ itens

    @Override
    public List<Item> items(UUID org, UUID id) {
        return jdbc.query("SELECT * FROM packing_list_item WHERE packing_list_id = ? AND organization_id = ?"
                + " ORDER BY position, id", (rs, i) -> item(rs), id, org);
    }

    @Override
    public void replaceItems(UUID org, UUID id, List<Item> items) {
        jdbc.update("DELETE FROM packing_list_item WHERE packing_list_id = ? AND organization_id = ?", id, org);
        int pos = 0;
        for (Item i : items) {
            jdbc.update("INSERT INTO packing_list_item (id, packing_list_id, organization_id, position, product_id,"
                    + " product_name, description, ncm, quantity, unit, net_weight_kg, gross_weight_kg,"
                    + " package_type, package_count, dimensions, marks, volume_m3)"
                    + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)", UUID.randomUUID(), id, org,
                    pos++, i.productId(), i.productName(), i.description(), i.ncm(), nz(i.quantity()), i.unit(),
                    nz(i.netWeightKg()), nz(i.grossWeightKg()), i.packageType(), i.packageCount(), i.dimensions(),
                    i.marks(), nz(i.volumeM3()));
        }
    }

    // ------------------------------------------------------------ cadastros

    @Override
    public Optional<ProductRef> product(UUID org, UUID id) {
        return jdbc.query("SELECT COALESCE(NULLIF(name, ''), description) AS n, description, ncm FROM product"
                + " WHERE id = ? AND organization_id = ?", (rs, i) -> new ProductRef(rs.getString("n"),
                        rs.getString("description"), rs.getString("ncm")), id, org).stream().findFirst();
    }

    @Override
    public Optional<BuyerRef> buyer(UUID org, UUID id) {
        return jdbc.query("SELECT name, country FROM customer WHERE id = ? AND organization_id = ?",
                (rs, i) -> new BuyerRef(rs.getString("name"), rs.getString("country")), id, org).stream()
                .findFirst();
    }

    @Override
    public boolean countryExists(String iso2) {
        return has(iso2) && !jdbc.queryForList("SELECT 1 FROM country WHERE upper(alpha2) = upper(?) LIMIT 1",
                iso2.trim()).isEmpty();
    }

    @Override
    public Optional<String> embarque(UUID org, UUID id) {
        return jdbc.query("SELECT COALESCE(NULLIF(reference, ''), id::text) FROM embarque WHERE id = ?"
                + " AND organization_id = ?", (rs, i) -> rs.getString(1), id, org).stream().findFirst();
    }

    @Override
    public Optional<ExporterRef> defaultExporter(UUID org) {
        return jdbc.query("SELECT razao_social, cnpj FROM legal_entity WHERE organization_id = ?"
                + " ORDER BY created_at LIMIT 1", (rs, i) -> new ExporterRef(rs.getString(1), rs.getString(2)), org)
                .stream().findFirst();
    }

    // ------------------------------------------------------------ invoice (somente leitura)

    @Override
    public Optional<InvoiceFacts> invoiceFacts(UUID org, UUID invoiceId) {
        List<Object[]> head = jdbc.query("SELECT invoice_number FROM commercial_invoice WHERE id = ?"
                + " AND organization_id = ?", (rs, i) -> new Object[] {rs.getString(1)}, invoiceId, org);
        if (head.isEmpty()) {
            return Optional.empty();
        }
        List<InvoiceLine> lines = jdbc.query("SELECT ncm, quantity FROM commercial_invoice_item"
                + " WHERE invoice_id = ? AND organization_id = ? ORDER BY position, id",
                (rs, i) -> new InvoiceLine(rs.getString(1), rs.getBigDecimal(2)), invoiceId, org);
        BigDecimal[] w = jdbc.queryForObject("SELECT COALESCE(SUM(gross_weight_kg), 0), COALESCE(SUM(net_weight_kg), 0)"
                + " FROM commercial_invoice_item WHERE invoice_id = ? AND organization_id = ?",
                (rs, i) -> new BigDecimal[] {rs.getBigDecimal(1), rs.getBigDecimal(2)}, invoiceId, org);
        return Optional.of(new InvoiceFacts(invoiceId, (String) head.get(0)[0], w[0], w[1], lines));
    }

    @Override
    public Optional<InvoiceSeed> invoiceSeed(UUID org, UUID invoiceId) {
        Optional<InvoiceFacts> facts = invoiceFacts(org, invoiceId);
        if (facts.isEmpty()) {
            return Optional.empty();
        }
        Header h = jdbc.queryForObject("SELECT exporter_name, exporter_cnpj, buyer_id, buyer_name, buyer_country,"
                + " port_origin, port_destination FROM commercial_invoice WHERE id = ? AND organization_id = ?",
                (rs, i) -> new Header(null, invoiceId, rs.getString(1), rs.getString(2),
                        rs.getObject(3, UUID.class), rs.getString(4), rs.getString(5), rs.getString(6),
                        rs.getString(7), null, null), invoiceId, org);
        List<Item> items = jdbc.query("SELECT product_id, product_name, commercial_description, ncm, quantity, unit,"
                + " net_weight_kg, gross_weight_kg FROM commercial_invoice_item WHERE invoice_id = ?"
                + " AND organization_id = ? ORDER BY position, id", (rs, i) -> {
                    String ncm = rs.getString("ncm");
                    return new Item(null, rs.getObject("product_id", UUID.class), rs.getString("product_name"),
                            rs.getString("commercial_description"), ncm == null ? null : ncm.replaceAll("\\D", ""),
                            rs.getBigDecimal("quantity"), rs.getString("unit"), rs.getBigDecimal("net_weight_kg"),
                            rs.getBigDecimal("gross_weight_kg"), null, 0, null, null, BigDecimal.ZERO);
                }, invoiceId, org);
        return Optional.of(new InvoiceSeed(facts.get(), h, items));
    }

    @Override
    public boolean invoiceHasPackingList(UUID org, UUID invoiceId, UUID exceptId) {
        return !jdbc.queryForList("SELECT 1 FROM packing_list WHERE organization_id = ? AND invoice_id = ?"
                + " AND (?::uuid IS NULL OR id <> ?::uuid) LIMIT 1", org, invoiceId, exceptId, exceptId).isEmpty();
    }

    // ------------------------------------------------------------ documentos e eventos

    @Override
    public List<Document> documents(UUID org, UUID id) {
        return jdbc.query("SELECT id, packing_list_id, kind, document_type, document_number, status, storage_key,"
                + " mime_type, size_bytes, file_name, ocr_summary::text AS ocr, created_at"
                + " FROM packing_list_document WHERE packing_list_id = ? AND organization_id = ?"
                + " ORDER BY created_at", (rs, i) -> new Document(rs.getObject("id", UUID.class),
                        rs.getObject("packing_list_id", UUID.class), rs.getString("kind"),
                        rs.getString("document_type"), rs.getString("document_number"), rs.getString("status"),
                        rs.getString("storage_key"), rs.getString("mime_type"),
                        rs.getObject("size_bytes", Long.class), rs.getString("file_name"), rs.getString("ocr"),
                        rs.getObject("created_at", OffsetDateTime.class)), id, org);
    }

    @Override
    public List<Event> events(UUID org, UUID id) {
        return jdbc.query("SELECT id, event, details, origin, user_name, created_at FROM packing_list_event"
                + " WHERE packing_list_id = ? AND organization_id = ? ORDER BY created_at DESC, id",
                (rs, i) -> new Event(rs.getObject("id", UUID.class), rs.getString("event"),
                        rs.getString("details"), rs.getString("origin"), rs.getString("user_name"),
                        rs.getObject("created_at", OffsetDateTime.class)), id, org);
    }

    @Override
    public void addEvent(UUID org, UUID id, UUID userId, String event, String details) {
        jdbc.update("INSERT INTO packing_list_event (id, packing_list_id, organization_id, event, details,"
                + " user_id, user_name, created_at) VALUES (?, ?, ?, ?, ?, ?, (SELECT name FROM app_user"
                + " WHERE id = ?), clock_timestamp())", UUID.randomUUID(), id, org, event, details, userId, userId);
    }

    @Override
    public Document addFile(UUID org, UUID id, String storageKey, String mime, long size, String fileName,
            String ocrSummaryJson) {
        UUID docId = UUID.randomUUID();
        jdbc.update("INSERT INTO packing_list_document (id, packing_list_id, organization_id, kind, document_type,"
                + " status, storage_key, mime_type, size_bytes, file_name, ocr_summary) VALUES (?, ?, ?, 'ARQUIVO',"
                + " 'PACKING_LIST', 'valid', ?, ?, ?, ?, ?::jsonb)", docId, id, org, storageKey, mime, size,
                fileName, ocrSummaryJson);
        return documents(org, id).stream().filter(d -> d.id().equals(docId)).findFirst().orElseThrow();
    }

    @Override
    public void updateOcrSummary(UUID org, UUID docId, String ocrSummaryJson) {
        jdbc.update("UPDATE packing_list_document SET ocr_summary = ?::jsonb WHERE id = ? AND organization_id = ?",
                ocrSummaryJson, docId, org);
    }

    @Override
    public void addEvent(UUID org, UUID id, UUID userId, String event, String details, String origin) {
        jdbc.update("INSERT INTO packing_list_event (id, packing_list_id, organization_id, event, details, origin,"
                + " user_id, user_name, created_at) VALUES (?, ?, ?, ?, ?, ?, ?, (SELECT name FROM app_user"
                + " WHERE id = ?), clock_timestamp())", UUID.randomUUID(), id, org, event, details, origin, userId,
                userId);
    }

    @Override
    public Optional<String[]> insight(UUID org, UUID id) {
        return jdbc.query("SELECT payload::text, input_hash, model, generated_at::text FROM packing_list_ai_insight"
                + " WHERE packing_list_id = ? AND organization_id = ?", (rs, i) -> new String[] {rs.getString(1),
                        rs.getString(2), rs.getString(3), rs.getString(4)}, id, org).stream().findFirst();
    }

    @Override
    public void saveInsight(UUID org, UUID id, String payloadJson, String inputHash, String model) {
        jdbc.update("INSERT INTO packing_list_ai_insight (packing_list_id, organization_id, payload, input_hash,"
                + " model, generated_at) VALUES (?, ?, ?::jsonb, ?, ?, now()) ON CONFLICT (packing_list_id) DO UPDATE"
                + " SET payload = EXCLUDED.payload, input_hash = EXCLUDED.input_hash, model = EXCLUDED.model,"
                + " generated_at = now()", id, org, payloadJson, inputHash, model);
    }

    // ------------------------------------------------------------ helpers

    private static PackingList packingList(ResultSet rs) throws SQLException {
        return new PackingList(rs.getObject("id", UUID.class), rs.getObject("organization_id", UUID.class),
                rs.getString("packing_list_number"), PackStatus.valueOf(rs.getString("status")),
                rs.getObject("invoice_id", UUID.class), rs.getString("invoice_number"),
                rs.getString("exporter_name"), rs.getString("exporter_cnpj"), rs.getObject("buyer_id", UUID.class),
                rs.getString("buyer_name"), rs.getString("buyer_country"), rs.getString("port_origin"),
                rs.getString("port_destination"), rs.getObject("embarque_id", UUID.class),
                rs.getString("embarque_ref"), rs.getObject("issue_date", LocalDate.class),
                rs.getString("observations"), rs.getInt("total_packages"), rs.getBigDecimal("total_gross_weight"),
                rs.getBigDecimal("total_net_weight"), rs.getBigDecimal("total_volume_m3"),
                rs.getBigDecimal("invoice_gross_weight"), rs.getBigDecimal("invoice_net_weight"),
                rs.getBigDecimal("weight_discrepancy_percent"), rs.getInt("completeness_score"),
                rs.getObject("created_by", UUID.class), rs.getString("created_by_name"),
                rs.getObject("created_at", OffsetDateTime.class), rs.getObject("updated_at", OffsetDateTime.class),
                rs.getLong("version"));
    }

    private static Item item(ResultSet rs) throws SQLException {
        return new Item(rs.getObject("id", UUID.class), rs.getObject("product_id", UUID.class),
                rs.getString("product_name"), rs.getString("description"), rs.getString("ncm"),
                rs.getBigDecimal("quantity"), rs.getString("unit"), rs.getBigDecimal("net_weight_kg"),
                rs.getBigDecimal("gross_weight_kg"), rs.getString("package_type"), rs.getInt("package_count"),
                rs.getString("dimensions"), rs.getString("marks"), rs.getBigDecimal("volume_m3"));
    }

    private static java.sql.Date date(LocalDate d) {
        return d == null ? null : java.sql.Date.valueOf(d);
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    private static boolean has(String s) {
        return s != null && !s.isBlank();
    }
}
