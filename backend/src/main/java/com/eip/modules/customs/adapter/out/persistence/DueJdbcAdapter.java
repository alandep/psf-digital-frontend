package com.eip.modules.customs.adapter.out.persistence;

import java.math.BigDecimal;
import java.sql.Array;
import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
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

import com.eip.modules.customs.domain.model.DueModel.Attribute;
import com.eip.modules.customs.domain.model.DueModel.Document;
import com.eip.modules.customs.domain.model.DueModel.DocumentRecord;
import com.eip.modules.customs.domain.model.DueModel.Insight;
import com.eip.modules.customs.domain.model.DueModel.Due;
import com.eip.modules.customs.domain.model.DueModel.Event;
import com.eip.modules.customs.domain.model.DueModel.ExportSeed;
import com.eip.modules.customs.domain.model.DueModel.Filter;
import com.eip.modules.customs.domain.model.DueModel.Header;
import com.eip.modules.customs.domain.model.DueModel.Item;
import com.eip.modules.customs.domain.model.DueModel.Metrics;
import com.eip.modules.customs.domain.model.DueModel.Options;
import com.eip.modules.customs.domain.model.DueModel.Summary;
import com.eip.modules.customs.domain.model.DueStatus;
import com.eip.modules.customs.domain.port.out.DuePort;

/**
 * JDBC adapter da DU-E. Cada operacao roda dentro de {@link #inTenant}, que fixa
 * {@code app.current_organization} na transacao (RLS FORCE). Le {@code export}, {@code export_item},
 * {@code product}, {@code customer}, {@code legal_entity} e {@code app_user} por SQL proprio,
 * sem importar outros modulos.
 */
@Repository
class DueJdbcAdapter implements DuePort {

    private static final String SELECT_DUE = "SELECT d.*, u.name AS created_by_name FROM due_declaration d"
            + " LEFT JOIN app_user u ON u.id = d.created_by";

    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;

    DueJdbcAdapter(JdbcTemplate jdbc, PlatformTransactionManager txManager) {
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
    public String nextReference(UUID organizationId) {
        int year = java.time.Year.now().getValue();
        Long n = jdbc.queryForObject("INSERT INTO due_reference_sequence (organization_id, year, last_value)"
                + " VALUES (?, ?, 1) ON CONFLICT (organization_id, year)"
                + " DO UPDATE SET last_value = due_reference_sequence.last_value + 1 RETURNING last_value",
                Long.class, organizationId, year);
        return String.format("BR%d%08d", year, n);
    }

    @Override
    public Due insert(UUID organizationId, UUID userId, UUID exportId, String reference, Header h) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO due_declaration (id, organization_id, export_id, reference, status, exporter_name,"
                + " exporter_cnpj, importer_name, destination_country, port_origin, port_destination, incoterm,"
                + " transport_mode, contract_number, invoice_number, currency, total_value, created_by)"
                + " VALUES (?, ?, ?, ?, 'RASCUNHO', ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                id, organizationId, exportId, reference, h.exporterName(), h.exporterCnpj(), h.importerName(),
                h.destinationCountry(), h.portOrigin(), h.portDestination(), h.incoterm(), h.transportMode(),
                h.contractNumber(), h.invoiceNumber(), h.currency(), h.totalValue(), userId);
        return find(organizationId, id).orElseThrow();
    }

    @Override
    public Optional<Due> find(UUID organizationId, UUID id) {
        return jdbc.query(SELECT_DUE + " WHERE d.id = ? AND d.organization_id = ?", (rs, i) -> due(rs), id,
                organizationId).stream().findFirst();
    }

    @Override
    public boolean update(Due due, Header h, long expectedVersion) {
        int rows = jdbc.update("UPDATE due_declaration SET exporter_name = ?, exporter_cnpj = ?, importer_name = ?,"
                + " destination_country = ?, port_origin = ?, port_destination = ?, incoterm = ?,"
                + " transport_mode = ?, contract_number = ?, invoice_number = ?, currency = ?, total_value = ?,"
                + " status = ?, numero_oficial = ?, updated_at = now(), version = version + 1"
                + " WHERE id = ? AND organization_id = ? AND version = ?",
                h.exporterName(), h.exporterCnpj(), h.importerName(), h.destinationCountry(), h.portOrigin(),
                h.portDestination(), h.incoterm(), h.transportMode(), h.contractNumber(), h.invoiceNumber(),
                h.currency(), h.totalValue(), due.status().name(), due.numeroOficial(), due.id(),
                due.organizationId(), expectedVersion);
        return rows == 1;
    }

    @Override
    public void saveEvaluation(UUID organizationId, UUID id, int score, int rejection, int completion) {
        jdbc.update("UPDATE due_declaration SET compliance_score = ?, rejection_probability = ?,"
                + " completion_percentage = ? WHERE id = ? AND organization_id = ?",
                score, rejection, completion, id, organizationId);
    }

    @Override
    public void touch(UUID organizationId, UUID id) {
        jdbc.update("UPDATE due_declaration SET updated_at = now() WHERE id = ? AND organization_id = ?", id,
                organizationId);
    }

    @Override
    public List<Summary> search(UUID organizationId, Filter f) {
        StringBuilder sql = new StringBuilder("SELECT d.*, u.name AS created_by_name,"
                + " (SELECT i.product_name FROM due_item i WHERE i.due_id = d.id ORDER BY i.position LIMIT 1) AS s_product,"
                + " (SELECT i.ncm FROM due_item i WHERE i.due_id = d.id ORDER BY i.position LIMIT 1) AS s_ncm,"
                + " (SELECT i.unit FROM due_item i WHERE i.due_id = d.id ORDER BY i.position LIMIT 1) AS s_unit,"
                + " (SELECT COALESCE(SUM(i.quantity), 0) FROM due_item i WHERE i.due_id = d.id) AS s_qty"
                + " FROM due_declaration d LEFT JOIN app_user u ON u.id = d.created_by WHERE d.organization_id = ?");
        List<Object> args = new ArrayList<>();
        args.add(organizationId);
        if (has(f.status())) {
            sql.append(" AND d.status = ?");
            args.add(DueStatus.parse(f.status()).map(Enum::name).orElse("__INVALIDO__"));
        }
        if (has(f.exporter())) {
            sql.append(" AND lower(d.exporter_name) = lower(?)");
            args.add(f.exporter().trim());
        }
        if (has(f.country())) {
            sql.append(" AND lower(d.destination_country) = lower(?)");
            args.add(f.country().trim());
        }
        if (has(f.port())) {
            sql.append(" AND (lower(d.port_origin) = lower(?) OR lower(d.port_destination) = lower(?))");
            args.add(f.port().trim());
            args.add(f.port().trim());
        }
        if (has(f.product())) {
            sql.append(" AND EXISTS (SELECT 1 FROM due_item i WHERE i.due_id = d.id AND i.product_name ILIKE ?)");
            args.add(like(f.product()));
        }
        if (f.from() != null) {
            sql.append(" AND d.created_at >= ?::date");
            args.add(f.from().toString());
        }
        if (f.to() != null) {
            sql.append(" AND d.created_at < (?::date + 1)");
            args.add(f.to().toString());
        }
        if (has(f.q())) {
            sql.append(" AND (d.reference ILIKE ? OR d.numero_oficial ILIKE ? OR d.exporter_name ILIKE ?"
                    + " OR d.importer_name ILIKE ? OR d.invoice_number ILIKE ? OR EXISTS (SELECT 1 FROM due_item i"
                    + " WHERE i.due_id = d.id AND (i.product_name ILIKE ? OR i.ncm ILIKE ?)))");
            String p = like(f.q());
            for (int k = 0; k < 7; k++) {
                args.add(p);
            }
        }
        sql.append(" ORDER BY d.created_at DESC LIMIT 500");
        return jdbc.query(sql.toString(), (rs, i) -> new Summary(due(rs), rs.getString("s_product"),
                rs.getString("s_ncm"), rs.getBigDecimal("s_qty"), rs.getString("s_unit")), args.toArray());
    }

    @Override
    public Metrics metrics(UUID organizationId) {
        return jdbc.queryForObject("SELECT count(*) AS total,"
                + " count(*) FILTER (WHERE status IN ('RASCUNHO','VALIDACAO','PRONTO_ENVIO')) AS drafts,"
                + " count(*) FILTER (WHERE status IN ('ENVIADO','RECEBIDO','EM_ANALISE')) AS sent,"
                + " count(*) FILTER (WHERE status IN ('LIBERADO','AVERBADO','CONCLUIDO')) AS approved,"
                + " count(*) FILTER (WHERE status = 'REJEITADO') AS rejected,"
                + " COALESCE(round(avg(compliance_score)), 0) AS avg_score"
                + " FROM due_declaration WHERE organization_id = ?",
                (rs, i) -> new Metrics(rs.getLong("total"), rs.getLong("drafts"), rs.getLong("sent"),
                        rs.getLong("approved"), rs.getLong("rejected"), rs.getInt("avg_score")),
                organizationId);
    }

    @Override
    public Options options(UUID organizationId) {
        return new Options(
                distinct("SELECT DISTINCT exporter_name FROM due_declaration WHERE organization_id = ?"
                        + " AND exporter_name IS NOT NULL AND exporter_name <> '' ORDER BY 1", organizationId),
                distinct("SELECT DISTINCT destination_country FROM due_declaration WHERE organization_id = ?"
                        + " AND destination_country IS NOT NULL AND destination_country <> '' ORDER BY 1",
                        organizationId),
                distinct("SELECT DISTINCT product_name FROM due_item WHERE organization_id = ?"
                        + " AND product_name IS NOT NULL AND product_name <> '' ORDER BY 1", organizationId),
                distinct("SELECT p FROM (SELECT port_origin AS p FROM due_declaration WHERE organization_id = ?"
                        + " UNION SELECT port_destination FROM due_declaration WHERE organization_id = ?) t"
                        + " WHERE p IS NOT NULL AND p <> '' ORDER BY 1", organizationId, organizationId));
    }

    @Override
    public List<Item> items(UUID organizationId, UUID dueId) {
        return jdbc.query("SELECT * FROM due_item WHERE due_id = ? AND organization_id = ? ORDER BY position",
                (rs, i) -> {
                    Array arr = rs.getArray("lots");
                    List<String> lots = arr == null ? List.of() : List.of((String[]) arr.getArray());
                    return new Item(rs.getObject("id", UUID.class), rs.getString("product_name"),
                            rs.getString("ncm"), rs.getBigDecimal("quantity"), rs.getString("unit"),
                            rs.getBigDecimal("unit_price"), rs.getBigDecimal("total_value"),
                            rs.getBigDecimal("net_weight_kg"), rs.getBigDecimal("gross_weight_kg"), lots);
                }, dueId, organizationId);
    }

    @Override
    public void replaceItems(UUID organizationId, UUID dueId, List<Item> items) {
        jdbc.update("DELETE FROM due_item WHERE due_id = ? AND organization_id = ?", dueId, organizationId);
        int pos = 0;
        for (Item it : items) {
            final int position = pos++;
            jdbc.update(con -> {
                var ps = con.prepareStatement("INSERT INTO due_item (id, due_id, organization_id, position,"
                        + " product_name, ncm, quantity, unit, unit_price, total_value, net_weight_kg,"
                        + " gross_weight_kg, lots) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)");
                ps.setObject(1, it.id() != null ? it.id() : UUID.randomUUID());
                ps.setObject(2, dueId);
                ps.setObject(3, organizationId);
                ps.setInt(4, position);
                ps.setString(5, it.productName());
                ps.setString(6, it.ncm());
                ps.setBigDecimal(7, it.quantity());
                ps.setString(8, it.unit());
                ps.setBigDecimal(9, it.unitPrice());
                ps.setBigDecimal(10, it.totalValue());
                ps.setBigDecimal(11, it.netWeightKg());
                ps.setBigDecimal(12, it.grossWeightKg());
                ps.setArray(13, con.createArrayOf("text", (it.lots() == null ? List.<String>of() : it.lots())
                        .toArray(new String[0])));
                return ps;
            });
        }
    }

    @Override
    public List<Attribute> attributes(UUID organizationId, UUID dueId) {
        return jdbc.query("SELECT * FROM due_attribute WHERE due_id = ? AND organization_id = ?"
                + " ORDER BY ncm, name", (rs, i) -> new Attribute(rs.getObject("id", UUID.class),
                        rs.getString("ncm"), rs.getString("name"), rs.getString("value"), rs.getBoolean("required"),
                        rs.getBoolean("ai_suggested"), rs.getInt("ai_confidence"), rs.getString("source")),
                dueId, organizationId);
    }

    @Override
    public void replaceAttributes(UUID organizationId, UUID dueId, List<Attribute> attributes) {
        jdbc.update("DELETE FROM due_attribute WHERE due_id = ? AND organization_id = ?", dueId, organizationId);
        for (Attribute a : attributes) {
            jdbc.update("INSERT INTO due_attribute (id, due_id, organization_id, ncm, name, value, required,"
                    + " ai_suggested, ai_confidence, source) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                    a.id() != null ? a.id() : UUID.randomUUID(), dueId, organizationId, a.ncm(), a.name(),
                    a.value(), a.required(), a.aiSuggested(), a.aiConfidence(), a.source());
        }
    }

    @Override
    public List<Document> documents(UUID organizationId, UUID dueId) {
        return jdbc.query("SELECT * FROM due_document WHERE due_id = ? AND organization_id = ?"
                + " ORDER BY linked_at", (rs, i) -> {
                    Date issue = rs.getDate("issue_date");
                    int ocr = rs.getInt("ocr_score");
                    return new Document(rs.getObject("id", UUID.class), rs.getObject("document_id", UUID.class),
                            rs.getString("doc_type"), rs.getString("doc_number"),
                            issue == null ? null : issue.toLocalDate(), rs.getString("status"),
                            rs.wasNull() ? null : ocr, rs.getObject("linked_at", OffsetDateTime.class));
                }, dueId, organizationId);
    }

    @Override
    public List<DocumentRecord> documentRecords(UUID organizationId, UUID dueId) {
        return jdbc.query("SELECT *, ocr_summary::text AS summary_text FROM due_document WHERE due_id = ?"
                + " AND organization_id = ? ORDER BY linked_at, id", (rs, i) -> {
                    Date issue = rs.getDate("issue_date");
                    int ocr = rs.getInt("ocr_score");
                    boolean noOcr = rs.wasNull();
                    Document d = new Document(rs.getObject("id", UUID.class), rs.getObject("document_id", UUID.class),
                            rs.getString("doc_type"), rs.getString("doc_number"),
                            issue == null ? null : issue.toLocalDate(), rs.getString("status"),
                            noOcr ? null : ocr, rs.getObject("linked_at", OffsetDateTime.class));
                    return new DocumentRecord(d, rs.getString("summary_text"));
                }, dueId, organizationId);
    }

    @Override
    public void addDocument(UUID organizationId, UUID dueId, UUID id, UUID documentId, String docType,
            String docNumber, java.time.LocalDate issueDate, String status, Integer ocrScore, String summaryJson) {
        jdbc.update("INSERT INTO due_document (id, due_id, organization_id, document_id, doc_type, doc_number,"
                + " issue_date, status, ocr_score, ocr_summary) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb)",
                id, dueId, organizationId, documentId, docType, docNumber,
                issueDate == null ? null : Date.valueOf(issueDate), status, ocrScore, summaryJson);
    }

    @Override
    public void updateDocument(UUID organizationId, UUID id, String docNumber, java.time.LocalDate issueDate,
            String status, Integer ocrScore, String summaryJson) {
        jdbc.update("UPDATE due_document SET doc_number = ?, issue_date = ?, status = ?, ocr_score = ?,"
                + " ocr_summary = ?::jsonb WHERE id = ? AND organization_id = ?", docNumber,
                issueDate == null ? null : Date.valueOf(issueDate), status, ocrScore, summaryJson, id,
                organizationId);
    }

    @Override
    public void updateDocumentSummary(UUID organizationId, UUID id, String summaryJson) {
        jdbc.update("UPDATE due_document SET ocr_summary = ?::jsonb WHERE id = ? AND organization_id = ?",
                summaryJson, id, organizationId);
    }

    @Override
    public void saveSnapshot(UUID organizationId, UUID id, String snapshotJson, String numeroOficial) {
        jdbc.update("UPDATE due_declaration SET siscomex_snapshot = ?::jsonb, last_siscomex_sync = now(),"
                + " numero_oficial = ?, updated_at = now() WHERE id = ? AND organization_id = ?",
                snapshotJson, numeroOficial, id, organizationId);
    }

    @Override
    public Optional<Insight> insight(UUID organizationId, UUID dueId) {
        return jdbc.query("SELECT payload::text AS p, input_hash, model, generated_at FROM due_ai_insight"
                + " WHERE due_id = ? AND organization_id = ?", (rs, i) -> new Insight(rs.getString("p"),
                        rs.getString("input_hash"), rs.getString("model"),
                        rs.getObject("generated_at", OffsetDateTime.class)), dueId, organizationId).stream()
                .findFirst();
    }

    @Override
    public void saveInsight(UUID organizationId, UUID dueId, String payloadJson, String inputHash, String model) {
        jdbc.update("INSERT INTO due_ai_insight (due_id, organization_id, payload, input_hash, model, generated_at)"
                + " VALUES (?, ?, ?::jsonb, ?, ?, now()) ON CONFLICT (due_id) DO UPDATE SET payload = EXCLUDED.payload,"
                + " input_hash = EXCLUDED.input_hash, model = EXCLUDED.model, generated_at = now()",
                dueId, organizationId, payloadJson, inputHash, model);
    }

    @Override
    public void addEvent(Event e) {
        jdbc.update("INSERT INTO due_event (id, due_id, organization_id, kind, status, action, details, integration,"
                + " user_id, user_name, ip, created_at)"
                + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, clock_timestamp())",
                e.id() != null ? e.id() : UUID.randomUUID(), e.dueId(), e.organizationId(), e.kind(), e.status(),
                e.action(), e.details(), e.integration(), e.userId(), e.userName(), e.ip());
    }

    @Override
    public List<Event> events(UUID organizationId, UUID dueId, boolean onlyStatus) {
        return jdbc.query("SELECT * FROM due_event WHERE due_id = ? AND organization_id = ?"
                + (onlyStatus ? " AND kind = 'STATUS'" : "") + " ORDER BY created_at, id",
                (rs, i) -> new Event(rs.getObject("id", UUID.class), rs.getObject("due_id", UUID.class),
                        rs.getObject("organization_id", UUID.class), rs.getString("kind"), rs.getString("status"),
                        rs.getString("action"), rs.getString("details"), rs.getString("integration"),
                        rs.getObject("user_id", UUID.class), rs.getString("user_name"), rs.getString("ip"),
                        rs.getObject("created_at", OffsetDateTime.class)), dueId, organizationId);
    }

    @Override
    public Optional<Header> exporterDefaults(UUID organizationId) {
        return jdbc.query("SELECT razao_social, cnpj FROM legal_entity WHERE organization_id = ?"
                + " ORDER BY created_at LIMIT 1", (rs, i) -> exporterOnly(rs.getString("razao_social"),
                        rs.getString("cnpj")), organizationId).stream().findFirst();
    }

    @Override
    public Optional<ExportSeed> exportSeed(UUID organizationId, UUID exportId) {
        List<Header> heads = jdbc.query("SELECT e.destination_country, e.incoterm, e.currency, e.total_amount,"
                + " c.name AS customer_name, c.country AS customer_country, le.razao_social, le.cnpj"
                + " FROM export e LEFT JOIN customer c ON c.id = e.customer_id"
                + " LEFT JOIN legal_entity le ON le.id = e.legal_entity_id"
                + " WHERE e.id = ? AND e.organization_id = ?", (rs, i) -> {
                    String country = rs.getString("destination_country");
                    if (country == null || country.isBlank()) {
                        country = rs.getString("customer_country");
                    }
                    String cur = rs.getString("currency");
                    return new Header(rs.getString("razao_social"), rs.getString("cnpj"),
                            rs.getString("customer_name"), country, null, null, rs.getString("incoterm"), null,
                            null, null, cur == null || cur.isBlank() ? "USD" : cur, rs.getBigDecimal("total_amount"));
                }, exportId, organizationId);
        if (heads.isEmpty()) {
            return Optional.empty();
        }
        List<Item> items = jdbc.query("SELECT i.id, COALESCE(NULLIF(i.description, ''), p.description) AS name,"
                + " p.ncm, i.quantity, i.unit_price FROM export_item i LEFT JOIN product p ON p.id = i.product_id"
                + " WHERE i.export_id = ? AND i.organization_id = ? ORDER BY i.id", (rs, i) -> {
                    BigDecimal q = nz(rs.getBigDecimal("quantity"));
                    BigDecimal pr = nz(rs.getBigDecimal("unit_price"));
                    String ncm = rs.getString("ncm");
                    return new Item(null, rs.getString("name"), ncm == null ? null : ncm.replaceAll("\\D", ""), q,
                            "UN", pr, q.multiply(pr).setScale(2, java.math.RoundingMode.HALF_UP), BigDecimal.ZERO,
                            BigDecimal.ZERO, List.of());
                }, exportId, organizationId);
        return Optional.of(new ExportSeed(exportId, heads.get(0), items));
    }

    @Override
    public String userName(UUID userId) {
        if (userId == null) {
            return null;
        }
        return jdbc.query("SELECT name FROM app_user WHERE id = ?", (rs, i) -> rs.getString(1), userId).stream()
                .findFirst().orElse(null);
    }

    private static Header exporterOnly(String name, String cnpj) {
        return new Header(name, cnpj, null, null, null, null, null, null, null, null, "USD", BigDecimal.ZERO);
    }

    private List<String> distinct(String sql, Object... args) {
        return jdbc.queryForList(sql, String.class, args);
    }

    private static Due due(ResultSet rs) throws SQLException {
        return new Due(rs.getObject("id", UUID.class), rs.getObject("organization_id", UUID.class),
                rs.getObject("export_id", UUID.class), rs.getString("reference"), rs.getString("numero_oficial"),
                DueStatus.valueOf(rs.getString("status")), rs.getString("exporter_name"),
                rs.getString("exporter_cnpj"), rs.getString("importer_name"), rs.getString("destination_country"),
                rs.getString("port_origin"), rs.getString("port_destination"), rs.getString("incoterm"),
                rs.getString("transport_mode"), rs.getString("contract_number"), rs.getString("invoice_number"),
                rs.getString("currency"), rs.getBigDecimal("total_value"), rs.getInt("compliance_score"),
                rs.getInt("rejection_probability"), rs.getInt("completion_percentage"),
                rs.getObject("last_siscomex_sync", OffsetDateTime.class), rs.getObject("created_by", UUID.class),
                rs.getString("created_by_name"), rs.getObject("created_at", OffsetDateTime.class),
                rs.getObject("updated_at", OffsetDateTime.class), rs.getLong("version"));
    }

    private static boolean has(String s) {
        return s != null && !s.isBlank();
    }

    private static String like(String s) {
        return "%" + s.trim().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
    }

    private static BigDecimal nz(BigDecimal n) {
        return n == null ? BigDecimal.ZERO : n;
    }
}
