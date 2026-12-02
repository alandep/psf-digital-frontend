package com.eip.modules.customs.adapter.out.persistence;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.eip.modules.customs.domain.model.ReModel;
import com.eip.modules.customs.domain.model.ReModel.Document;
import com.eip.modules.customs.domain.model.ReModel.Event;
import com.eip.modules.customs.domain.model.ReModel.Filter;
import com.eip.modules.customs.domain.model.ReModel.Header;
import com.eip.modules.customs.domain.model.ReModel.Item;
import com.eip.modules.customs.domain.model.ReModel.LegalEntityRef;
import com.eip.modules.customs.domain.model.ReModel.Metrics;
import com.eip.modules.customs.domain.model.ReModel.Options;
import com.eip.modules.customs.domain.model.ReModel.Re;
import com.eip.modules.customs.domain.model.ReModel.ReferenceData;
import com.eip.modules.customs.domain.model.ReStatus;
import com.eip.modules.customs.domain.model.ReValidator;
import com.eip.modules.customs.domain.port.out.RePort;

/**
 * JDBC adapter do RE. Cada operacao roda em {@link #inTenant}, que fixa {@code app.current_organization}
 * na transacao (RLS FORCE). Le {@code legal_entity}, {@code customer}, {@code country},
 * {@code porto_referencia}, {@code porto}, {@code ncm_classification} e {@code app_user} por SQL proprio.
 */
@Repository
class ReJdbcAdapter implements RePort {

    private static final String SELECT_RE = "SELECT r.*, u.name AS created_by_name,"
            + " COALESCE(d.numero_oficial, d.reference) AS linked_due_number,"
            + " (SELECT i.product_name FROM re_item i WHERE i.re_id = r.id ORDER BY i.position LIMIT 1) AS s_product"
            + " FROM re_record r LEFT JOIN app_user u ON u.id = r.created_by"
            + " LEFT JOIN due_declaration d ON d.id = r.linked_due_id";

    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;

    ReJdbcAdapter(JdbcTemplate jdbc, PlatformTransactionManager txManager) {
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
    public Re insertManual(UUID organizationId, UUID userId, Header h) {
        UUID id = UUID.randomUUID();
        String number = h.reNumber() != null && !h.reNumber().isBlank() ? h.reNumber().trim()
                : "RE" + java.time.Year.now().getValue() + id.toString().replace("-", "").substring(0, 8).toUpperCase();
        jdbc.update("INSERT INTO re_record (id, organization_id, re_number, status, exporter_name, exporter_cnpj,"
                + " client_name, destination_country, incoterm, port_origin, transport_mode, operation_nature,"
                + " currency, total_value, original_source, original_date, created_by)"
                + " VALUES (?, ?, ?, 'PENDENTE', ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'MANUAL', ?, ?)",
                id, organizationId, number, h.exporterName(), h.exporterCnpj(), h.clientName(),
                h.destinationCountry(), h.incoterm(), h.portOrigin(), h.transportMode(), h.operationNature(),
                h.currency(), h.totalValue(), h.originalDate() == null ? null : java.sql.Date.valueOf(h.originalDate()),
                userId);
        return find(organizationId, id).orElseThrow();
    }

    @Override
    public Re insertImported(UUID organizationId, UUID userId, Header h, String source) {
        UUID id = UUID.randomUUID();
        String number = has(h.reNumber()) ? h.reNumber().trim()
                : "RE" + java.time.Year.now().getValue() + id.toString().replace("-", "").substring(0, 8).toUpperCase();
        jdbc.update("INSERT INTO re_record (id, organization_id, re_number, status, exporter_name, exporter_cnpj,"
                + " client_name, destination_country, incoterm, port_origin, transport_mode, operation_nature,"
                + " currency, total_value, original_source, original_date, created_by, imported_at)"
                + " VALUES (?, ?, ?, 'IMPORTADO', ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, now())",
                id, organizationId, number, h.exporterName(), h.exporterCnpj(), h.clientName(),
                h.destinationCountry(), h.incoterm(), h.portOrigin(), h.transportMode(), h.operationNature(),
                has(h.currency()) ? h.currency() : "USD", h.totalValue() == null ? java.math.BigDecimal.ZERO
                        : h.totalValue(),
                source, h.originalDate() == null ? null : java.sql.Date.valueOf(h.originalDate()), userId);
        return find(organizationId, id).orElseThrow();
    }

    @Override
    public boolean reNumberExists(UUID organizationId, String reNumber) {
        return exists("SELECT 1 FROM re_record WHERE organization_id = ? AND re_number = ? LIMIT 1", organizationId,
                reNumber);
    }

    @Override
    public void addDocument(UUID organizationId, UUID reId, String docType, String docNumber, String status,
            String storageKey, String ocrSummaryJson) {
        jdbc.update("INSERT INTO re_document (id, re_id, organization_id, doc_type, doc_number, status, storage_key,"
                + " ocr_summary) VALUES (?, ?, ?, ?, ?, ?, ?, ?::jsonb)", UUID.randomUUID(), reId, organizationId,
                docType, docNumber, status, storageKey, ocrSummaryJson);
    }

    @Override
    public void linkDue(UUID organizationId, UUID reId, UUID dueId) {
        jdbc.update("UPDATE re_record SET linked_due_id = ?, status = 'CONVERTIDO', updated_at = now(),"
                + " version = version + 1 WHERE id = ? AND organization_id = ?", dueId, reId, organizationId);
    }

    @Override
    public Optional<ReModel.Insight> insight(UUID organizationId, UUID reId) {
        return jdbc.query("SELECT payload::text AS p, input_hash, model, generated_at FROM re_ai_insight"
                + " WHERE re_id = ? AND organization_id = ?",
                (rs, i) -> new ReModel.Insight(rs.getString("p"), rs.getString("input_hash"), rs.getString("model"),
                        rs.getObject("generated_at", OffsetDateTime.class)),
                reId, organizationId).stream().findFirst();
    }

    @Override
    public void saveInsight(UUID organizationId, UUID reId, String payloadJson, String inputHash, String model) {
        jdbc.update("INSERT INTO re_ai_insight (re_id, organization_id, payload, input_hash, model, generated_at)"
                + " VALUES (?, ?, ?::jsonb, ?, ?, now()) ON CONFLICT (re_id) DO UPDATE SET payload = EXCLUDED.payload,"
                + " input_hash = EXCLUDED.input_hash, model = EXCLUDED.model, generated_at = now()",
                reId, organizationId, payloadJson, inputHash, model);
    }

    @Override
    public Optional<Re> find(UUID organizationId, UUID id) {
        return jdbc.query(SELECT_RE + " WHERE r.id = ? AND r.organization_id = ?", (rs, i) -> re(rs), id,
                organizationId).stream().findFirst();
    }

    @Override
    public boolean update(UUID organizationId, UUID id, Header h, ReStatus status, long expectedVersion) {
        int rows = jdbc.update("UPDATE re_record SET re_number = COALESCE(NULLIF(?, ''), re_number),"
                + " exporter_name = ?, exporter_cnpj = ?, client_name = ?, destination_country = ?, incoterm = ?,"
                + " port_origin = ?, transport_mode = ?, operation_nature = ?, currency = ?, total_value = ?,"
                + " original_date = ?, status = ?, updated_at = now(), version = version + 1"
                + " WHERE id = ? AND organization_id = ? AND version = ?",
                h.reNumber(), h.exporterName(), h.exporterCnpj(), h.clientName(), h.destinationCountry(),
                h.incoterm(), h.portOrigin(), h.transportMode(), h.operationNature(), h.currency(), h.totalValue(),
                h.originalDate() == null ? null : java.sql.Date.valueOf(h.originalDate()), status.name(), id,
                organizationId, expectedVersion);
        return rows == 1;
    }

    @Override
    public void saveEvaluation(UUID organizationId, UUID id, ReStatus status, int migrationScore,
            int consistencyScore) {
        jdbc.update("UPDATE re_record SET status = ?, migration_score = ?, consistency_score = ?,"
                + " updated_at = now() WHERE id = ? AND organization_id = ?", status.name(), migrationScore,
                consistencyScore, id, organizationId);
    }

    @Override
    public void setStatus(UUID organizationId, UUID id, ReStatus status) {
        jdbc.update("UPDATE re_record SET status = ?, updated_at = now(), version = version + 1"
                + " WHERE id = ? AND organization_id = ?", status.name(), id, organizationId);
    }

    @Override
    public List<Re> search(UUID organizationId, Filter f) {
        StringBuilder sql = new StringBuilder(SELECT_RE + " WHERE r.organization_id = ?");
        List<Object> args = new ArrayList<>();
        args.add(organizationId);
        if (has(f.status())) {
            sql.append(" AND r.status = ?");
            args.add(ReStatus.parse(f.status()).map(Enum::name).orElse("__INVALIDO__"));
        }
        if (has(f.exporter())) {
            sql.append(" AND lower(r.exporter_name) = lower(?)");
            args.add(f.exporter().trim());
        }
        if (has(f.country())) {
            sql.append(" AND lower(r.destination_country) = lower(?)");
            args.add(f.country().trim());
        }
        if (has(f.product())) {
            sql.append(" AND EXISTS (SELECT 1 FROM re_item i WHERE i.re_id = r.id AND i.product_name ILIKE ?)");
            args.add(like(f.product()));
        }
        if (f.from() != null) {
            sql.append(" AND COALESCE(r.original_date, r.created_at::date) >= ?::date");
            args.add(f.from().toString());
        }
        if (f.to() != null) {
            sql.append(" AND COALESCE(r.original_date, r.created_at::date) <= ?::date");
            args.add(f.to().toString());
        }
        if ("COM".equalsIgnoreCase(f.linkDue())) {
            sql.append(" AND r.linked_due_id IS NOT NULL");
        } else if ("SEM".equalsIgnoreCase(f.linkDue())) {
            sql.append(" AND r.linked_due_id IS NULL");
        }
        if (has(f.q())) {
            sql.append(" AND (r.re_number ILIKE ? OR r.exporter_name ILIKE ? OR r.exporter_cnpj ILIKE ?"
                    + " OR r.client_name ILIKE ? OR EXISTS (SELECT 1 FROM re_item i WHERE i.re_id = r.id"
                    + " AND (i.product_name ILIKE ? OR i.ncm ILIKE ?)))");
            String p = like(f.q());
            for (int k = 0; k < 6; k++) {
                args.add(p);
            }
        }
        sql.append(" ORDER BY r.created_at DESC LIMIT 500");
        return jdbc.query(sql.toString(), (rs, i) -> re(rs), args.toArray());
    }

    @Override
    public Metrics metrics(UUID organizationId) {
        return jdbc.queryForObject("SELECT count(*) AS total,"
                + " count(*) FILTER (WHERE status = 'IMPORTADO') AS imported,"
                + " count(*) FILTER (WHERE status = 'CONVERTIDO') AS converted,"
                + " count(*) FILTER (WHERE status = 'PENDENTE') AS pending,"
                + " count(*) FILTER (WHERE status = 'DIVERGENTE') AS divergent,"
                + " COALESCE(round(avg(migration_score)), 0) AS avg_score"
                + " FROM re_record WHERE organization_id = ?",
                (rs, i) -> new Metrics(rs.getLong("total"), rs.getLong("imported"), rs.getLong("converted"),
                        rs.getLong("pending"), rs.getLong("divergent"), rs.getInt("avg_score")),
                organizationId);
    }

    @Override
    public Options options(UUID organizationId) {
        return new Options(
                distinct("SELECT DISTINCT exporter_name FROM re_record WHERE organization_id = ?"
                        + " AND exporter_name IS NOT NULL AND exporter_name <> '' ORDER BY 1", organizationId),
                distinct("SELECT DISTINCT destination_country FROM re_record WHERE organization_id = ?"
                        + " AND destination_country IS NOT NULL AND destination_country <> '' ORDER BY 1",
                        organizationId),
                distinct("SELECT DISTINCT product_name FROM re_item WHERE organization_id = ?"
                        + " AND product_name IS NOT NULL AND product_name <> '' ORDER BY 1", organizationId));
    }

    @Override
    public List<Item> items(UUID organizationId, UUID reId) {
        return jdbc.query("SELECT * FROM re_item WHERE re_id = ? AND organization_id = ? ORDER BY position",
                (rs, i) -> new Item(rs.getObject("id", UUID.class), rs.getString("product_name"),
                        rs.getString("ncm"), rs.getBigDecimal("quantity"), rs.getString("unit"),
                        rs.getBigDecimal("value"), rs.getBigDecimal("net_weight_kg"),
                        rs.getBigDecimal("gross_weight_kg"), rs.getString("lot")),
                reId, organizationId);
    }

    @Override
    public void replaceItems(UUID organizationId, UUID reId, List<Item> items) {
        jdbc.update("DELETE FROM re_item WHERE re_id = ? AND organization_id = ?", reId, organizationId);
        int pos = 0;
        for (Item it : items) {
            jdbc.update("INSERT INTO re_item (id, re_id, organization_id, position, product_name, ncm, quantity,"
                    + " unit, value, net_weight_kg, gross_weight_kg, lot) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                    it.id() != null ? it.id() : UUID.randomUUID(), reId, organizationId, pos++, it.productName(),
                    it.ncm(), nz(it.quantity()), it.unit(), nz(it.value()), nz(it.netWeightKg()),
                    nz(it.grossWeightKg()), it.lot());
        }
    }

    @Override
    public List<Document> documents(UUID organizationId, UUID reId) {
        return jdbc.query("SELECT * FROM re_document WHERE re_id = ? AND organization_id = ? ORDER BY created_at",
                (rs, i) -> new Document(rs.getObject("id", UUID.class), rs.getString("doc_type"),
                        rs.getString("doc_number"), rs.getString("status"), date(rs, "issue_date")),
                reId, organizationId);
    }

    @Override
    public List<Event> events(UUID organizationId, UUID reId) {
        return jdbc.query("SELECT * FROM re_event WHERE re_id = ? AND organization_id = ? ORDER BY created_at DESC",
                (rs, i) -> new Event(rs.getObject("id", UUID.class), rs.getString("event"),
                        rs.getString("details"), rs.getString("user_name"),
                        rs.getObject("created_at", OffsetDateTime.class)),
                reId, organizationId);
    }

    @Override
    public void addEvent(UUID organizationId, UUID reId, UUID userId, String event, String details) {
        jdbc.update("INSERT INTO re_event (id, re_id, organization_id, event, details, user_id, user_name)"
                + " VALUES (?, ?, ?, ?, ?, ?, (SELECT name FROM app_user WHERE id = ?))", UUID.randomUUID(), reId,
                organizationId, event, details, userId, userId);
    }

    @Override
    public ReferenceData referenceData(UUID organizationId, Re re, List<Item> items) {
        List<LegalEntityRef> entities = jdbc.query("SELECT cnpj, razao_social FROM legal_entity"
                + " WHERE organization_id = ? ORDER BY created_at",
                (rs, i) -> new LegalEntityRef(ReValidator.digits(rs.getString("cnpj")), rs.getString("razao_social")),
                organizationId);
        boolean client = has(re.clientName()) && exists("SELECT 1 FROM customer WHERE organization_id = ?"
                + " AND lower(name) = lower(?) LIMIT 1", organizationId, re.clientName().trim());
        boolean country = has(re.destinationCountry()) && exists("SELECT 1 FROM country WHERE lower(alpha2) = lower(?)"
                + " OR lower(alpha3) = lower(?) OR lower(name_pt) = lower(?) OR lower(name_en) = lower(?) LIMIT 1",
                re.destinationCountry().trim(), re.destinationCountry().trim(), re.destinationCountry().trim(),
                re.destinationCountry().trim());
        boolean port = false;
        if (has(re.portOrigin())) {
            String raw = re.portOrigin().trim();
            String code = raw.contains(" - ") ? raw.substring(0, raw.indexOf(" - ")).trim() : raw;
            port = exists("SELECT 1 FROM porto_referencia WHERE ativo AND (lower(codigo) = lower(?)"
                    + " OR lower(nome) = lower(?) OR lower(codigo) = lower(?)) LIMIT 1", raw, raw, code)
                    || exists("SELECT 1 FROM porto WHERE organization_id = ? AND (lower(code) = lower(?)"
                            + " OR lower(name) = lower(?) OR lower(code) = lower(?)) LIMIT 1", organizationId, raw,
                            raw, code);
        }
        boolean catalog = exists("SELECT 1 FROM ncm_classification WHERE organization_id = ? AND ncm_code IS NOT NULL"
                + " LIMIT 1", organizationId);
        Set<String> known = new HashSet<>();
        if (catalog) {
            known.addAll(jdbc.query("SELECT DISTINCT regexp_replace(ncm_code, '\\D', '', 'g') AS n"
                    + " FROM ncm_classification WHERE organization_id = ? AND ncm_code IS NOT NULL",
                    (rs, i) -> rs.getString("n"), organizationId));
        }
        return new ReferenceData(entities, client, country, port, catalog, known);
    }

    @Override
    public String organizationName(UUID organizationId) {
        return jdbc.query("SELECT name FROM organization WHERE id = ?", (rs, i) -> rs.getString(1), organizationId)
                .stream().findFirst().orElse("");
    }

    // ------------------------------------------------------------------ helpers

    private Re re(ResultSet rs) throws SQLException {
        return new Re(rs.getObject("id", UUID.class), rs.getObject("organization_id", UUID.class),
                rs.getString("re_number"), ReStatus.parse(rs.getString("status")).orElse(ReStatus.PENDENTE),
                rs.getString("exporter_name"), rs.getString("exporter_cnpj"), rs.getString("client_name"),
                rs.getString("destination_country"), rs.getString("s_product"), rs.getString("incoterm"),
                rs.getString("port_origin"), rs.getString("transport_mode"), rs.getString("operation_nature"),
                rs.getString("currency"), rs.getBigDecimal("total_value"), rs.getString("original_source"),
                date(rs, "original_date"), (Integer) rs.getObject("migration_score"),
                (Integer) rs.getObject("consistency_score"), rs.getObject("linked_due_id", UUID.class),
                rs.getString("linked_due_number"), rs.getObject("linked_export_id", UUID.class),
                rs.getString("created_by_name"), rs.getObject("created_at", OffsetDateTime.class),
                rs.getObject("imported_at", OffsetDateTime.class), rs.getObject("updated_at", OffsetDateTime.class),
                rs.getLong("version"));
    }

    private boolean exists(String sql, Object... args) {
        return !jdbc.queryForList(sql, args).isEmpty();
    }

    private List<String> distinct(String sql, Object... args) {
        return jdbc.query(sql, (rs, i) -> rs.getString(1), args);
    }

    private static LocalDate date(ResultSet rs, String col) throws SQLException {
        java.sql.Date d = rs.getDate(col);
        return d == null ? null : d.toLocalDate();
    }

    private static java.math.BigDecimal nz(java.math.BigDecimal v) {
        return v == null ? java.math.BigDecimal.ZERO : v;
    }

    private static boolean has(String s) {
        return s != null && !s.isBlank();
    }

    private static String like(String s) {
        return "%" + s.trim().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
    }
}
