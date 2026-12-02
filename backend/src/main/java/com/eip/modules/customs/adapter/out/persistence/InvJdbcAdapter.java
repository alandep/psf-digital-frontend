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

import com.eip.modules.customs.domain.model.InvModel.Document;
import com.eip.modules.customs.domain.model.InvModel.Event;
import com.eip.modules.customs.domain.model.InvModel.ExportSeed;
import com.eip.modules.customs.domain.model.InvModel.Filter;
import com.eip.modules.customs.domain.model.InvModel.Header;
import com.eip.modules.customs.domain.model.InvModel.Invoice;
import com.eip.modules.customs.domain.model.InvModel.Item;
import com.eip.modules.customs.domain.model.InvModel.Options;
import com.eip.modules.customs.domain.model.InvModel.ReferenceData;
import com.eip.modules.customs.domain.model.InvModel.Totals;
import com.eip.modules.customs.domain.model.InvStatus;
import com.eip.modules.customs.domain.port.out.InvPort;

/**
 * JDBC adapter da Commercial Invoice. Cada operacao roda em {@link #inTenant}, que fixa
 * {@code app.current_organization} na transacao (RLS FORCE). Le {@code product}, {@code customer},
 * {@code country}, {@code export}, {@code export_item}, {@code due_declaration}, {@code legal_entity} e
 * {@code app_user} por SQL proprio.
 */
@Repository
class InvJdbcAdapter implements InvPort {

    private static final String SELECT = "SELECT c.*, e.reference AS export_ref,"
            + " COALESCE(d.numero_oficial, d.reference) AS due_ref, u.name AS created_by_name"
            + " FROM commercial_invoice c LEFT JOIN export e ON e.id = c.export_id"
            + " LEFT JOIN due_declaration d ON d.id = c.due_id LEFT JOIN app_user u ON u.id = c.created_by";

    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;

    InvJdbcAdapter(JdbcTemplate jdbc, PlatformTransactionManager txManager) {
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

    // ------------------------------------------------------------ invoices

    @Override
    public List<Invoice> search(UUID org, Filter f) {
        StringBuilder sql = new StringBuilder(SELECT).append(" WHERE c.organization_id = ?");
        List<Object> args = new ArrayList<>();
        args.add(org);
        if (has(f.status())) {
            sql.append(" AND c.status = ?");
            args.add(f.status().trim().toUpperCase());
        }
        if (has(f.buyer())) {
            sql.append(" AND c.buyer_name ILIKE ?");
            args.add("%" + f.buyer().trim() + "%");
        }
        if (has(f.country())) {
            sql.append(" AND upper(c.buyer_country) = upper(?)");
            args.add(f.country().trim());
        }
        if (has(f.currency())) {
            sql.append(" AND upper(c.currency) = upper(?)");
            args.add(f.currency().trim());
        }
        if (has(f.port())) {
            sql.append(" AND (c.port_origin ILIKE ? OR c.port_destination ILIKE ?)");
            String like = "%" + f.port().trim() + "%";
            args.add(like);
            args.add(like);
        }
        if (f.from() != null) {
            sql.append(" AND c.issue_date >= ?");
            args.add(java.sql.Date.valueOf(f.from()));
        }
        if (f.to() != null) {
            sql.append(" AND c.issue_date <= ?");
            args.add(java.sql.Date.valueOf(f.to()));
        }
        if (has(f.q())) {
            sql.append(" AND (c.invoice_number ILIKE ? OR c.buyer_name ILIKE ? OR c.exporter_name ILIKE ?"
                    + " OR c.contract_number ILIKE ?)");
            String like = "%" + f.q().trim() + "%";
            args.add(like);
            args.add(like);
            args.add(like);
            args.add(like);
        }
        sql.append(" ORDER BY c.created_at DESC");
        return jdbc.query(sql.toString(), (rs, i) -> invoice(rs), args.toArray());
    }

    @Override
    public Optional<Invoice> find(UUID org, UUID id) {
        return jdbc.query(SELECT + " WHERE c.id = ? AND c.organization_id = ?", (rs, i) -> invoice(rs), id, org)
                .stream().findFirst();
    }

    @Override
    public Invoice insert(UUID org, UUID userId, Header h, InvStatus status) {
        UUID id = UUID.randomUUID();
        String number = has(h.invoiceNumber()) ? h.invoiceNumber().trim() : nextNumber(org);
        jdbc.update("INSERT INTO commercial_invoice (id, organization_id, invoice_number, status, exporter_name,"
                + " exporter_cnpj, buyer_id, buyer_name, buyer_address, buyer_country, port_origin,"
                + " port_destination, incoterm, payment_method, sale_condition, currency, exchange_rate,"
                + " exchange_rate_date, exchange_rate_source, issue_date, freight, insurance, discount,"
                + " other_expenses, contract_number, export_id, due_id, packing_list_number, created_by)"
                + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                id, org, number, status.name(), h.exporterName(), h.exporterCnpj(), h.buyerId(), h.buyerName(),
                h.buyerAddress(), h.buyerCountry(), h.portOrigin(), h.portDestination(), h.incoterm(),
                h.paymentMethod(), h.saleCondition(), h.currency(), h.exchangeRate(), date(h.exchangeRateDate()),
                h.exchangeRateSource(), date(h.issueDate()), nz(h.freight()), nz(h.insurance()), nz(h.discount()),
                nz(h.otherExpenses()), h.contractNumber(), h.exportId(), h.dueId(), h.packingListNumber(), userId);
        return find(org, id).orElseThrow();
    }

    private String nextNumber(UUID org) {
        int year = java.time.Year.now().getValue();
        Long n = jdbc.queryForObject("INSERT INTO commercial_invoice_number_sequence (organization_id, year,"
                + " last_value) VALUES (?, ?, 1) ON CONFLICT (organization_id, year) DO UPDATE SET last_value ="
                + " commercial_invoice_number_sequence.last_value + 1 RETURNING last_value", Long.class, org, year);
        return String.format("INV-%d-%05d", year, n);
    }

    @Override
    public boolean update(UUID org, UUID id, Header h, InvStatus status, long expectedVersion) {
        return jdbc.update("UPDATE commercial_invoice SET invoice_number = COALESCE(NULLIF(?, ''), invoice_number),"
                + " status = ?, exporter_name = ?, exporter_cnpj = ?, buyer_id = ?, buyer_name = ?,"
                + " buyer_address = ?, buyer_country = ?, port_origin = ?, port_destination = ?, incoterm = ?,"
                + " payment_method = ?, sale_condition = ?, currency = ?, exchange_rate = ?,"
                + " exchange_rate_date = ?, exchange_rate_source = ?, issue_date = ?, freight = ?, insurance = ?,"
                + " discount = ?, other_expenses = ?, contract_number = ?, export_id = ?, due_id = ?,"
                + " packing_list_number = ?, updated_at = now(), version = version + 1"
                + " WHERE id = ? AND organization_id = ? AND version = ?",
                h.invoiceNumber(), status.name(), h.exporterName(), h.exporterCnpj(), h.buyerId(), h.buyerName(),
                h.buyerAddress(), h.buyerCountry(), h.portOrigin(), h.portDestination(), h.incoterm(),
                h.paymentMethod(), h.saleCondition(), h.currency(), h.exchangeRate(), date(h.exchangeRateDate()),
                h.exchangeRateSource(), date(h.issueDate()), nz(h.freight()), nz(h.insurance()), nz(h.discount()),
                nz(h.otherExpenses()), h.contractNumber(), h.exportId(), h.dueId(), h.packingListNumber(), id, org,
                expectedVersion) > 0;
    }

    @Override
    public void setStatus(UUID org, UUID id, InvStatus status) {
        jdbc.update("UPDATE commercial_invoice SET status = ?, updated_at = now(), version = version + 1"
                + " WHERE id = ? AND organization_id = ?", status.name(), id, org);
    }

    @Override
    public void saveTotals(UUID org, UUID id, Totals t) {
        jdbc.update("UPDATE commercial_invoice SET subtotal = ?, total_value = ?, total_net_weight = ?,"
                + " total_gross_weight = ?, total_quantity = ?, updated_at = now()"
                + " WHERE id = ? AND organization_id = ?", t.subtotal(), t.totalValue(), t.netWeight(),
                t.grossWeight(), t.quantity(), id, org);
    }

    @Override
    public void saveEvaluation(UUID org, UUID id, int score, int rejectionProbability, int completion) {
        jdbc.update("UPDATE commercial_invoice SET doc_score = ?, rejection_probability = ?,"
                + " completion_percentage = ?, updated_at = now() WHERE id = ? AND organization_id = ?", score,
                rejectionProbability, completion, id, org);
    }

    @Override
    public Options options(UUID org) {
        return new Options(
                distinct("SELECT DISTINCT buyer_name FROM commercial_invoice WHERE organization_id = ?"
                        + " AND buyer_name IS NOT NULL AND buyer_name <> '' ORDER BY 1", org),
                distinct("SELECT DISTINCT buyer_country FROM commercial_invoice WHERE organization_id = ?"
                        + " AND buyer_country IS NOT NULL AND buyer_country <> '' ORDER BY 1", org),
                distinct("SELECT DISTINCT currency FROM commercial_invoice WHERE organization_id = ?"
                        + " AND currency IS NOT NULL AND currency <> '' ORDER BY 1", org),
                distinct("SELECT p FROM (SELECT port_origin AS p FROM commercial_invoice WHERE organization_id = ?"
                        + " UNION SELECT port_destination FROM commercial_invoice WHERE organization_id = ?) x"
                        + " WHERE p IS NOT NULL AND p <> '' ORDER BY 1", org, org));
    }

    // ------------------------------------------------------------ itens

    @Override
    public List<Item> items(UUID org, UUID invoiceId) {
        return jdbc.query("SELECT * FROM commercial_invoice_item WHERE invoice_id = ? AND organization_id = ?"
                + " ORDER BY position, id", (rs, i) -> item(rs), invoiceId, org);
    }

    @Override
    public void replaceItems(UUID org, UUID invoiceId, List<Item> items) {
        jdbc.update("DELETE FROM commercial_invoice_item WHERE invoice_id = ? AND organization_id = ?", invoiceId,
                org);
        int pos = 0;
        for (Item i : items) {
            jdbc.update("INSERT INTO commercial_invoice_item (id, invoice_id, organization_id, position, product_id,"
                    + " product_name, commercial_description, technical_description, ncm, quantity, unit,"
                    + " net_weight_kg, gross_weight_kg, unit_price, total_value, country_origin, lot)"
                    + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)", UUID.randomUUID(), invoiceId,
                    org, pos++, i.productId(), i.productName(), i.commercialDescription(), i.technicalDescription(),
                    i.ncm(), nz(i.quantity()), i.unit(), nz(i.netWeightKg()), nz(i.grossWeightKg()),
                    nz(i.unitPrice()), nz(i.totalValue()), i.countryOrigin(), i.lot());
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
        return jdbc.query("SELECT name, address, country FROM customer WHERE id = ? AND organization_id = ?",
                (rs, i) -> new BuyerRef(rs.getString("name"), rs.getString("address"), rs.getString("country")), id,
                org).stream().findFirst();
    }

    @Override
    public boolean countryExists(String iso2) {
        return has(iso2) && exists("SELECT 1 FROM country WHERE upper(alpha2) = upper(?) LIMIT 1", iso2.trim());
    }

    @Override
    public Optional<ExportRef> export(UUID org, UUID id) {
        return jdbc.query("SELECT e.reference, l.razao_social, l.cnpj FROM export e LEFT JOIN legal_entity l"
                + " ON l.id = e.legal_entity_id WHERE e.id = ? AND e.organization_id = ?",
                (rs, i) -> new ExportRef(rs.getString(1), rs.getString(2), rs.getString(3)), id, org).stream()
                .findFirst();
    }

    @Override
    public Optional<String> dueNumber(UUID org, UUID id) {
        return jdbc.query("SELECT COALESCE(numero_oficial, reference) FROM due_declaration WHERE id = ?"
                + " AND organization_id = ?", (rs, i) -> rs.getString(1), id, org).stream().findFirst();
    }

    @Override
    public Optional<ExporterRef> defaultExporter(UUID org) {
        return jdbc.query("SELECT razao_social, cnpj FROM legal_entity WHERE organization_id = ?"
                + " ORDER BY created_at LIMIT 1", (rs, i) -> new ExporterRef(rs.getString(1), rs.getString(2)), org)
                .stream().findFirst();
    }

    @Override
    public Optional<ExportSeed> exportSeed(UUID org, UUID exportId) {
        List<Header> heads = jdbc.query("SELECT e.destination_country, e.incoterm, e.currency, e.customer_id,"
                + " c.name AS customer_name, c.address AS customer_address, c.country AS customer_country,"
                + " le.razao_social, le.cnpj FROM export e LEFT JOIN customer c ON c.id = e.customer_id"
                + " LEFT JOIN legal_entity le ON le.id = e.legal_entity_id"
                + " WHERE e.id = ? AND e.organization_id = ?", (rs, i) -> {
                    String country = rs.getString("destination_country");
                    if (!has(country)) {
                        country = rs.getString("customer_country");
                    }
                    String cur = rs.getString("currency");
                    return new Header(null, rs.getString("razao_social"), rs.getString("cnpj"),
                            rs.getObject("customer_id", UUID.class), rs.getString("customer_name"),
                            rs.getString("customer_address"), country, null, null, rs.getString("incoterm"), null,
                            null, has(cur) ? cur : "USD", null, null, null, null, BigDecimal.ZERO, BigDecimal.ZERO,
                            BigDecimal.ZERO, BigDecimal.ZERO, null, exportId, null, null);
                }, exportId, org);
        if (heads.isEmpty()) {
            return Optional.empty();
        }
        List<Item> items = jdbc.query("SELECT i.product_id, COALESCE(NULLIF(p.name, ''), p.description) AS pname,"
                + " COALESCE(NULLIF(i.description, ''), p.description) AS descr, p.ncm, i.quantity, i.unit_price"
                + " FROM export_item i LEFT JOIN product p ON p.id = i.product_id"
                + " WHERE i.export_id = ? AND i.organization_id = ? ORDER BY i.id", (rs, i) -> {
                    BigDecimal q = nz(rs.getBigDecimal("quantity"));
                    BigDecimal pr = nz(rs.getBigDecimal("unit_price"));
                    String ncm = rs.getString("ncm");
                    return new Item(null, rs.getObject("product_id", UUID.class), rs.getString("pname"),
                            rs.getString("descr"), null, ncm == null ? null : ncm.replaceAll("\\D", ""), q, "UN",
                            BigDecimal.ZERO, BigDecimal.ZERO, pr,
                            q.multiply(pr).setScale(2, java.math.RoundingMode.HALF_UP), "BR", null);
                }, exportId, org);
        UUID dueId = jdbc.query("SELECT id FROM due_declaration WHERE export_id = ? AND organization_id = ?"
                + " ORDER BY created_at DESC LIMIT 1", (rs, i) -> rs.getObject(1, UUID.class), exportId, org)
                .stream().findFirst().orElse(null);
        return Optional.of(new ExportSeed(exportId, dueId, heads.get(0), items));
    }

    @Override
    public ReferenceData reference(UUID org, Invoice inv) {
        boolean buyer = inv.buyerId() != null
                && exists("SELECT 1 FROM customer WHERE id = ? AND organization_id = ?", inv.buyerId(), org);
        return new ReferenceData(buyer, countryExists(inv.buyerCountry()));
    }

    // ------------------------------------------------------------ documentos e eventos

    @Override
    public List<Document> documents(UUID org, UUID invoiceId) {
        return jdbc.query("SELECT id, invoice_id, kind, document_type, document_number, status, storage_key,"
                + " mime_type, size_bytes, file_name, ocr_summary::text AS ocr, created_at"
                + " FROM commercial_invoice_document WHERE invoice_id = ? AND organization_id = ?"
                + " ORDER BY created_at", (rs, i) -> new Document(rs.getObject("id", UUID.class),
                        rs.getObject("invoice_id", UUID.class), rs.getString("kind"), rs.getString("document_type"),
                        rs.getString("document_number"), rs.getString("status"), rs.getString("storage_key"),
                        rs.getString("mime_type"), rs.getObject("size_bytes", Long.class),
                        rs.getString("file_name"), rs.getString("ocr"),
                        rs.getObject("created_at", OffsetDateTime.class)), invoiceId, org);
    }

    @Override
    public Document addRelatedDocument(UUID org, UUID invoiceId, String type, String number, String status) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO commercial_invoice_document (id, invoice_id, organization_id, kind, document_type,"
                + " document_number, status) VALUES (?, ?, ?, 'RELACIONADO', ?, ?, ?)", id, invoiceId, org, type,
                number, status);
        return documents(org, invoiceId).stream().filter(d -> d.id().equals(id)).findFirst().orElseThrow();
    }

    @Override
    public boolean deleteRelatedDocument(UUID org, UUID invoiceId, UUID docId) {
        return jdbc.update("DELETE FROM commercial_invoice_document WHERE id = ? AND invoice_id = ?"
                + " AND organization_id = ? AND kind = 'RELACIONADO'", docId, invoiceId, org) > 0;
    }

    @Override
    public List<Event> events(UUID org, UUID invoiceId) {
        return jdbc.query("SELECT id, event, details, origin, user_name, created_at FROM commercial_invoice_event"
                + " WHERE invoice_id = ? AND organization_id = ? ORDER BY created_at DESC, id",
                (rs, i) -> new Event(rs.getObject("id", UUID.class), rs.getString("event"),
                        rs.getString("details"), rs.getString("origin"), rs.getString("user_name"),
                        rs.getObject("created_at", OffsetDateTime.class)), invoiceId, org);
    }

    @Override
    public void addEvent(UUID org, UUID invoiceId, UUID userId, String event, String details) {
        jdbc.update("INSERT INTO commercial_invoice_event (id, invoice_id, organization_id, event, details,"
                + " user_id, user_name, created_at) VALUES (?, ?, ?, ?, ?, ?, (SELECT name FROM app_user"
                + " WHERE id = ?), clock_timestamp())", UUID.randomUUID(), invoiceId, org, event, details, userId,
                userId);
    }

    @Override
    public Document addFile(UUID org, UUID invoiceId, String storageKey, String mime, long size, String fileName,
            String ocrSummaryJson) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO commercial_invoice_document (id, invoice_id, organization_id, kind, document_type,"
                + " status, storage_key, mime_type, size_bytes, file_name, ocr_summary) VALUES (?, ?, ?, 'ARQUIVO',"
                + " 'COMMERCIAL_INVOICE', 'valid', ?, ?, ?, ?, ?::jsonb)", id, invoiceId, org, storageKey, mime, size,
                fileName, ocrSummaryJson);
        return documents(org, invoiceId).stream().filter(d -> d.id().equals(id)).findFirst().orElseThrow();
    }

    @Override
    public void updateOcrSummary(UUID org, UUID docId, String ocrSummaryJson) {
        jdbc.update("UPDATE commercial_invoice_document SET ocr_summary = ?::jsonb WHERE id = ? AND organization_id = ?",
                ocrSummaryJson, docId, org);
    }

    @Override
    public void addEvent(UUID org, UUID invoiceId, UUID userId, String event, String details, String origin) {
        jdbc.update("INSERT INTO commercial_invoice_event (id, invoice_id, organization_id, event, details, origin,"
                + " user_id, user_name, created_at) VALUES (?, ?, ?, ?, ?, ?, ?, (SELECT name FROM app_user"
                + " WHERE id = ?), clock_timestamp())", UUID.randomUUID(), invoiceId, org, event, details, origin,
                userId, userId);
    }

    @Override
    public Optional<String[]> insight(UUID org, UUID invoiceId) {
        return jdbc.query("SELECT payload::text, input_hash, model, generated_at::text FROM commercial_invoice_ai_insight"
                + " WHERE invoice_id = ? AND organization_id = ?", (rs, i) -> new String[] {rs.getString(1),
                        rs.getString(2), rs.getString(3), rs.getString(4)}, invoiceId, org).stream().findFirst();
    }

    @Override
    public void saveInsight(UUID org, UUID invoiceId, String payloadJson, String inputHash, String model) {
        jdbc.update("INSERT INTO commercial_invoice_ai_insight (invoice_id, organization_id, payload, input_hash, model,"
                + " generated_at) VALUES (?, ?, ?::jsonb, ?, ?, now()) ON CONFLICT (invoice_id) DO UPDATE SET"
                + " payload = EXCLUDED.payload, input_hash = EXCLUDED.input_hash, model = EXCLUDED.model,"
                + " generated_at = now()", invoiceId, org, payloadJson, inputHash, model);
    }
    // ------------------------------------------------------------ helpers

    private static Invoice invoice(ResultSet rs) throws SQLException {
        return new Invoice(rs.getObject("id", UUID.class), rs.getObject("organization_id", UUID.class),
                rs.getString("invoice_number"), InvStatus.valueOf(rs.getString("status")),
                rs.getString("exporter_name"), rs.getString("exporter_cnpj"), rs.getObject("buyer_id", UUID.class),
                rs.getString("buyer_name"), rs.getString("buyer_address"), rs.getString("buyer_country"),
                rs.getString("port_origin"), rs.getString("port_destination"), rs.getString("incoterm"),
                rs.getString("payment_method"), rs.getString("sale_condition"), rs.getString("currency"),
                rs.getBigDecimal("exchange_rate"), rs.getObject("exchange_rate_date", LocalDate.class),
                rs.getString("exchange_rate_source"), rs.getObject("issue_date", LocalDate.class),
                rs.getBigDecimal("subtotal"), rs.getBigDecimal("freight"), rs.getBigDecimal("insurance"),
                rs.getBigDecimal("discount"), rs.getBigDecimal("other_expenses"), rs.getBigDecimal("total_value"),
                rs.getBigDecimal("total_net_weight"), rs.getBigDecimal("total_gross_weight"),
                rs.getBigDecimal("total_quantity"), rs.getString("contract_number"),
                rs.getObject("export_id", UUID.class), rs.getObject("due_id", UUID.class),
                rs.getString("packing_list_number"), rs.getInt("completion_percentage"),
                rs.getObject("doc_score", Integer.class), rs.getObject("rejection_probability", Integer.class),
                rs.getObject("created_by", UUID.class), rs.getString("created_by_name"),
                rs.getObject("created_at", OffsetDateTime.class), rs.getObject("updated_at", OffsetDateTime.class),
                rs.getLong("version"), rs.getString("export_ref"), rs.getString("due_ref"));
    }

    private static Item item(ResultSet rs) throws SQLException {
        return new Item(rs.getObject("id", UUID.class), rs.getObject("product_id", UUID.class),
                rs.getString("product_name"), rs.getString("commercial_description"),
                rs.getString("technical_description"), rs.getString("ncm"), rs.getBigDecimal("quantity"),
                rs.getString("unit"), rs.getBigDecimal("net_weight_kg"), rs.getBigDecimal("gross_weight_kg"),
                rs.getBigDecimal("unit_price"), rs.getBigDecimal("total_value"), rs.getString("country_origin"),
                rs.getString("lot"));
    }

    private List<String> distinct(String sql, Object... args) {
        return jdbc.query(sql, (rs, i) -> rs.getString(1), args);
    }

    private boolean exists(String sql, Object... args) {
        return !jdbc.queryForList(sql, args).isEmpty();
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
