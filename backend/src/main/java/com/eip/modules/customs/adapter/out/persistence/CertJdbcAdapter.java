package com.eip.modules.customs.adapter.out.persistence;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.eip.modules.customs.domain.model.CertModel.Cert;
import com.eip.modules.customs.domain.model.CertModel.Document;
import com.eip.modules.customs.domain.model.CertModel.Event;
import com.eip.modules.customs.domain.model.CertModel.Filter;
import com.eip.modules.customs.domain.model.CertModel.Header;
import com.eip.modules.customs.domain.model.CertModel.Options;
import com.eip.modules.customs.domain.model.CertModel.ReferenceData;
import com.eip.modules.customs.domain.model.CertModel.Requirement;
import com.eip.modules.customs.domain.model.CertStatus;
import com.eip.modules.customs.domain.model.CertTipo;
import com.eip.modules.customs.domain.port.out.CertPort;

/**
 * JDBC adapter dos certificados. Cada operacao roda em {@link #inTenant}, que fixa
 * {@code app.current_organization} na transacao (RLS FORCE). Le {@code product}, {@code customer},
 * {@code country}, {@code export}, {@code due_declaration}, {@code legal_entity} e {@code app_user} por SQL proprio.
 */
@Repository
class CertJdbcAdapter implements CertPort {

    private static final String SELECT = "SELECT c.*, e.reference AS export_ref,"
            + " COALESCE(d.numero_oficial, d.reference) AS due_ref FROM export_certificate c"
            + " LEFT JOIN export e ON e.id = c.export_id LEFT JOIN due_declaration d ON d.id = c.due_id";

    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;

    CertJdbcAdapter(JdbcTemplate jdbc, PlatformTransactionManager txManager) {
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

    // ------------------------------------------------------------ certificados

    @Override
    public List<Cert> search(UUID org, Filter f) {
        StringBuilder sql = new StringBuilder(SELECT).append(" WHERE c.organization_id = ?");
        List<Object> args = new ArrayList<>();
        args.add(org);
        if (has(f.tipo())) {
            sql.append(" AND c.tipo = ?");
            args.add(f.tipo().trim().toUpperCase());
        }
        if (has(f.country())) {
            sql.append(" AND upper(c.destination_country) = upper(?)");
            args.add(f.country().trim());
        }
        if (has(f.product())) {
            sql.append(" AND c.product_name ILIKE ?");
            args.add("%" + f.product().trim() + "%");
        }
        if (has(f.authority())) {
            sql.append(" AND c.issuing_authority ILIKE ?");
            args.add("%" + f.authority().trim() + "%");
        }
        if (f.expiryFrom() != null) {
            sql.append(" AND c.expiry_date >= ?");
            args.add(java.sql.Date.valueOf(f.expiryFrom()));
        }
        if (f.expiryTo() != null) {
            sql.append(" AND c.expiry_date <= ?");
            args.add(java.sql.Date.valueOf(f.expiryTo()));
        }
        if (has(f.q())) {
            sql.append(" AND (c.certificate_number ILIKE ? OR c.product_name ILIKE ? OR c.importer_name ILIKE ?"
                    + " OR c.ncm ILIKE ?)");
            String like = "%" + f.q().trim() + "%";
            args.add(like);
            args.add(like);
            args.add(like);
            args.add(like);
        }
        sql.append(" ORDER BY c.created_at DESC");
        return jdbc.query(sql.toString(), (rs, i) -> cert(rs), args.toArray());
    }

    @Override
    public Optional<Cert> find(UUID org, UUID id) {
        return jdbc.query(SELECT + " WHERE c.id = ? AND c.organization_id = ?", (rs, i) -> cert(rs), id, org)
                .stream().findFirst();
    }

    @Override
    public Cert insert(UUID org, UUID userId, Header h, CertStatus status, UUID renewedFrom) {
        UUID id = UUID.randomUUID();
        String number = has(h.certificateNumber()) ? h.certificateNumber().trim() : nextNumber(org);
        jdbc.update("INSERT INTO export_certificate (id, organization_id, certificate_number, tipo, status,"
                + " product_id, product_name, ncm, destination_country, exporter_name, importer_id, importer_name,"
                + " issuing_authority, issue_date, expiry_date, export_id, due_id, lot_number, notes, renewed_from,"
                + " created_by) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                id, org, number, h.tipo().name(), status.name(), h.productId(), h.productName(), h.ncm(),
                h.destinationCountry(), h.exporterName(), h.importerId(), h.importerName(), h.issuingAuthority(),
                date(h.issueDate()), date(h.expiryDate()), h.exportId(), h.dueId(), h.lotNumber(), h.notes(),
                renewedFrom, userId);
        return find(org, id).orElseThrow();
    }

    private String nextNumber(UUID org) {
        int year = java.time.Year.now().getValue();
        Long n = jdbc.queryForObject("INSERT INTO certificate_number_sequence (organization_id, year, last_value)"
                + " VALUES (?, ?, 1) ON CONFLICT (organization_id, year) DO UPDATE SET last_value ="
                + " certificate_number_sequence.last_value + 1 RETURNING last_value", Long.class, org, year);
        return String.format("CERT-%d-%05d", year, n);
    }

    @Override
    public boolean update(UUID org, UUID id, Header h, long expectedVersion) {
        return jdbc.update("UPDATE export_certificate SET certificate_number = COALESCE(NULLIF(?, ''),"
                + " certificate_number), tipo = ?, product_id = ?, product_name = ?, ncm = ?,"
                + " destination_country = ?, exporter_name = ?, importer_id = ?, importer_name = ?,"
                + " issuing_authority = ?, issue_date = ?, expiry_date = ?, export_id = ?, due_id = ?,"
                + " lot_number = ?, notes = ?, updated_at = now(), version = version + 1"
                + " WHERE id = ? AND organization_id = ? AND version = ?",
                h.certificateNumber(), h.tipo().name(), h.productId(), h.productName(), h.ncm(),
                h.destinationCountry(), h.exporterName(), h.importerId(), h.importerName(), h.issuingAuthority(),
                date(h.issueDate()), date(h.expiryDate()), h.exportId(), h.dueId(), h.lotNumber(), h.notes(), id,
                org, expectedVersion) > 0;
    }

    @Override
    public void setStatus(UUID org, UUID id, CertStatus status) {
        jdbc.update("UPDATE export_certificate SET status = ?, updated_at = now(), version = version + 1"
                + " WHERE id = ? AND organization_id = ?", status.name(), id, org);
    }

    @Override
    public void saveEvaluation(UUID org, UUID id, int score, String risk) {
        jdbc.update("UPDATE export_certificate SET compliance_score = ?, rejection_risk = ?, updated_at = now()"
                + " WHERE id = ? AND organization_id = ?", score, risk, id, org);
    }

    @Override
    public Options options(UUID org) {
        return new Options(
                distinct("SELECT DISTINCT destination_country FROM export_certificate WHERE organization_id = ?"
                        + " AND destination_country IS NOT NULL AND destination_country <> '' ORDER BY 1", org),
                distinct("SELECT DISTINCT product_name FROM export_certificate WHERE organization_id = ?"
                        + " AND product_name IS NOT NULL AND product_name <> '' ORDER BY 1", org));
    }

    // ------------------------------------------------------------ cadastros

    @Override
    public Optional<ProductRef> product(UUID org, UUID id) {
        return jdbc.query("SELECT COALESCE(NULLIF(name, ''), description) AS n, ncm FROM product"
                + " WHERE id = ? AND organization_id = ?", (rs, i) -> new ProductRef(rs.getString("n"),
                        rs.getString("ncm")), id, org).stream().findFirst();
    }

    @Override
    public Optional<String> customerName(UUID org, UUID id) {
        return jdbc.query("SELECT name FROM customer WHERE id = ? AND organization_id = ?",
                (rs, i) -> rs.getString(1), id, org).stream().findFirst();
    }

    @Override
    public boolean countryExists(String iso2) {
        return has(iso2) && exists("SELECT 1 FROM country WHERE upper(alpha2) = upper(?) LIMIT 1", iso2.trim());
    }

    @Override
    public Optional<ExportRef> export(UUID org, UUID id) {
        return jdbc.query("SELECT e.reference, l.razao_social FROM export e LEFT JOIN legal_entity l"
                + " ON l.id = e.legal_entity_id WHERE e.id = ? AND e.organization_id = ?",
                (rs, i) -> new ExportRef(rs.getString(1), rs.getString(2)), id, org).stream().findFirst();
    }

    @Override
    public Optional<String> dueNumber(UUID org, UUID id) {
        return jdbc.query("SELECT COALESCE(numero_oficial, reference) FROM due_declaration WHERE id = ?"
                + " AND organization_id = ?", (rs, i) -> rs.getString(1), id, org).stream().findFirst();
    }

    @Override
    public Optional<String> defaultExporterName(UUID org) {
        return jdbc.query("SELECT razao_social FROM legal_entity WHERE organization_id = ?"
                + " ORDER BY created_at LIMIT 1", (rs, i) -> rs.getString(1), org).stream().findFirst();
    }

    @Override
    public ReferenceData reference(UUID org, Cert c, LocalDate today) {
        boolean product = c.productId() != null
                && exists("SELECT 1 FROM product WHERE id = ? AND organization_id = ?", c.productId(), org);
        boolean importer = c.importerId() != null
                && exists("SELECT 1 FROM customer WHERE id = ? AND organization_id = ?", c.importerId(), org);
        boolean file = exists("SELECT 1 FROM export_certificate_document WHERE certificate_id = ?"
                + " AND organization_id = ? AND kind = 'ARQUIVO' LIMIT 1", c.id(), org);
        List<String> missing = new ArrayList<>();
        if (c.exportId() != null || c.dueId() != null) {
            Set<CertTipo> covered = coveredTipos(org, c.exportId(), c.dueId(), today);
            for (Requirement r : applicableRequirements(org, c.destinationCountry(), c.ncm())) {
                if ("OBRIGATORIO".equals(r.level()) && !covered.contains(r.tipo())
                        && !missing.contains(r.tipo().label())) {
                    missing.add(r.tipo().label());
                }
            }
        }
        return new ReferenceData(product, importer, countryExists(c.destinationCountry()), file, missing);
    }

    // ------------------------------------------------------------ exigencias

    @Override
    public List<Requirement> applicableRequirements(UUID org, String country, String ncm) {
        String digits = ncm == null ? "" : ncm.replaceAll("\\D", "");
        return jdbc.query("SELECT * FROM certificate_requirement WHERE (organization_id IS NULL OR"
                + " organization_id = ?) AND (country = '*' OR country = upper(?)) AND (ncm_prefix = '*'"
                + " OR ? LIKE ncm_prefix || '%') ORDER BY tipo, ncm_prefix DESC, country DESC",
                (rs, i) -> requirement(rs), org, country == null ? "" : country.trim(), digits);
    }

    @Override
    public Set<CertTipo> coveredTipos(UUID org, UUID exportId, UUID dueId, LocalDate today) {
        Set<CertTipo> out = EnumSet.noneOf(CertTipo.class);
        if (exportId == null && dueId == null) {
            return out;
        }
        StringBuilder sql = new StringBuilder("SELECT DISTINCT tipo FROM export_certificate WHERE"
                + " organization_id = ? AND status IN ('EMITIDO','VALIDO','VINCULADO')"
                + " AND (expiry_date IS NULL OR expiry_date >= ?) AND (");
        List<Object> args = new ArrayList<>();
        args.add(org);
        args.add(java.sql.Date.valueOf(today));
        if (exportId != null) {
            sql.append("export_id = ?");
            args.add(exportId);
        }
        if (dueId != null) {
            sql.append(exportId != null ? " OR due_id = ?" : "due_id = ?");
            args.add(dueId);
        }
        sql.append(")");
        jdbc.query(sql.toString(), rs -> {
            out.add(CertTipo.valueOf(rs.getString(1)));
        }, args.toArray());
        return out;
    }

    @Override
    public List<Requirement> requirements(UUID org) {
        return jdbc.query("SELECT * FROM certificate_requirement WHERE organization_id IS NULL OR"
                + " organization_id = ? ORDER BY country, ncm_prefix, tipo", (rs, i) -> requirement(rs), org);
    }

    @Override
    public Optional<Requirement> findRequirement(UUID org, UUID id) {
        return jdbc.query("SELECT * FROM certificate_requirement WHERE id = ? AND (organization_id IS NULL"
                + " OR organization_id = ?)", (rs, i) -> requirement(rs), id, org).stream().findFirst();
    }

    @Override
    public Requirement insertRequirement(UUID org, Requirement r) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO certificate_requirement (id, organization_id, country, ncm_prefix, tipo, level,"
                + " issuing_authority, estimated_processing_days, validity_months, notes, source)"
                + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)", id, org, r.country(), r.ncmPrefix(),
                r.tipo().name(), r.level(), r.issuingAuthority(), r.estimatedProcessingDays(), r.validityMonths(),
                r.notes(), r.source());
        return findRequirement(org, id).orElseThrow();
    }

    @Override
    public boolean updateRequirement(UUID org, UUID id, Requirement r) {
        return jdbc.update("UPDATE certificate_requirement SET country = ?, ncm_prefix = ?, tipo = ?, level = ?,"
                + " issuing_authority = ?, estimated_processing_days = ?, validity_months = ?, notes = ?,"
                + " source = ?, updated_at = now() WHERE id = ? AND organization_id = ?", r.country(),
                r.ncmPrefix(), r.tipo().name(), r.level(), r.issuingAuthority(), r.estimatedProcessingDays(),
                r.validityMonths(), r.notes(), r.source(), id, org) > 0;
    }

    @Override
    public boolean deleteRequirement(UUID org, UUID id) {
        return jdbc.update("DELETE FROM certificate_requirement WHERE id = ? AND organization_id = ?", id, org) > 0;
    }

    // ------------------------------------------------------------ documentos e eventos

    @Override
    public List<Document> documents(UUID org, UUID certId) {
        return jdbc.query("SELECT id, certificate_id, kind, document_type, document_number, entity, storage_key,"
                + " mime_type, size_bytes, file_name, ocr_summary::text AS ocr, created_at"
                + " FROM export_certificate_document WHERE certificate_id = ? AND organization_id = ?"
                + " ORDER BY created_at", (rs, i) -> new Document(rs.getObject("id", UUID.class),
                        rs.getObject("certificate_id", UUID.class), rs.getString("kind"),
                        rs.getString("document_type"), rs.getString("document_number"), rs.getString("entity"),
                        rs.getString("storage_key"), rs.getString("mime_type"),
                        rs.getObject("size_bytes", Long.class), rs.getString("file_name"), rs.getString("ocr"),
                        rs.getObject("created_at", OffsetDateTime.class)), certId, org);
    }

    @Override
    public Document addRelatedDocument(UUID org, UUID certId, String type, String number, String entity) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO export_certificate_document (id, certificate_id, organization_id, kind,"
                + " document_type, document_number, entity) VALUES (?, ?, ?, 'RELACIONADO', ?, ?, ?)", id, certId,
                org, type, number, entity);
        return documents(org, certId).stream().filter(d -> d.id().equals(id)).findFirst().orElseThrow();
    }

    @Override
    public boolean deleteRelatedDocument(UUID org, UUID certId, UUID docId) {
        return jdbc.update("DELETE FROM export_certificate_document WHERE id = ? AND certificate_id = ?"
                + " AND organization_id = ? AND kind = 'RELACIONADO'", docId, certId, org) > 0;
    }

    @Override
    public List<Event> events(UUID org, UUID certId) {
        return jdbc.query("SELECT id, event, details, origin, user_name, created_at FROM export_certificate_event"
                + " WHERE certificate_id = ? AND organization_id = ? ORDER BY created_at DESC, id",
                (rs, i) -> new Event(rs.getObject("id", UUID.class), rs.getString("event"),
                        rs.getString("details"), rs.getString("origin"), rs.getString("user_name"),
                        rs.getObject("created_at", OffsetDateTime.class)), certId, org);
    }

    @Override
    public void addEvent(UUID org, UUID certId, UUID userId, String event, String details) {
        jdbc.update("INSERT INTO export_certificate_event (id, certificate_id, organization_id, event, details,"
                + " user_id, user_name) VALUES (?, ?, ?, ?, ?, ?, (SELECT name FROM app_user WHERE id = ?))",
                UUID.randomUUID(), certId, org, event, details, userId, userId);
    }

    @Override
    public Document addFile(UUID org, UUID certId, String storageKey, String mime, long size, String fileName,
            String ocrSummaryJson) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO export_certificate_document (id, certificate_id, organization_id, kind,"
                + " document_type, storage_key, mime_type, size_bytes, file_name, ocr_summary)"
                + " VALUES (?, ?, ?, 'ARQUIVO', 'CERTIFICADO', ?, ?, ?, ?, ?::jsonb)", id, certId, org, storageKey,
                mime, size, fileName, ocrSummaryJson);
        return documents(org, certId).stream().filter(d -> d.id().equals(id)).findFirst().orElseThrow();
    }

    @Override
    public void updateOcrSummary(UUID org, UUID docId, String ocrSummaryJson) {
        jdbc.update("UPDATE export_certificate_document SET ocr_summary = ?::jsonb WHERE id = ? AND organization_id = ?",
                ocrSummaryJson, docId, org);
    }

    @Override
    public void addEvent(UUID org, UUID certId, UUID userId, String event, String details, String origin) {
        jdbc.update("INSERT INTO export_certificate_event (id, certificate_id, organization_id, event, details,"
                + " origin, user_id, user_name) VALUES (?, ?, ?, ?, ?, ?, ?, (SELECT name FROM app_user WHERE id = ?))",
                UUID.randomUUID(), certId, org, event, details, origin, userId, userId);
    }

    @Override
    public Optional<String[]> insight(UUID org, UUID certId) {
        return jdbc.query("SELECT payload::text, input_hash, model, generated_at::text FROM export_certificate_ai_insight"
                + " WHERE certificate_id = ? AND organization_id = ?", (rs, i) -> new String[] {rs.getString(1),
                        rs.getString(2), rs.getString(3), rs.getString(4)}, certId, org).stream().findFirst();
    }

    @Override
    public void saveInsight(UUID org, UUID certId, String payloadJson, String inputHash, String model) {
        jdbc.update("INSERT INTO export_certificate_ai_insight (certificate_id, organization_id, payload, input_hash,"
                + " model, generated_at) VALUES (?, ?, ?::jsonb, ?, ?, now()) ON CONFLICT (certificate_id) DO UPDATE"
                + " SET payload = EXCLUDED.payload, input_hash = EXCLUDED.input_hash, model = EXCLUDED.model,"
                + " generated_at = now()", certId, org, payloadJson, inputHash, model);
    }
    // ------------------------------------------------------------ helpers

    private static Cert cert(ResultSet rs) throws SQLException {
        return new Cert(rs.getObject("id", UUID.class), rs.getObject("organization_id", UUID.class),
                rs.getString("certificate_number"), CertTipo.valueOf(rs.getString("tipo")),
                CertStatus.valueOf(rs.getString("status")), rs.getObject("product_id", UUID.class),
                rs.getString("product_name"), rs.getString("ncm"), rs.getString("destination_country"),
                rs.getString("exporter_name"), rs.getObject("importer_id", UUID.class),
                rs.getString("importer_name"), rs.getString("issuing_authority"),
                rs.getObject("issue_date", LocalDate.class), rs.getObject("expiry_date", LocalDate.class),
                rs.getObject("export_id", UUID.class), rs.getObject("due_id", UUID.class),
                rs.getString("lot_number"), rs.getObject("compliance_score", Integer.class),
                rs.getString("rejection_risk"), rs.getString("notes"), rs.getObject("renewed_from", UUID.class),
                rs.getObject("created_by", UUID.class), rs.getObject("created_at", OffsetDateTime.class),
                rs.getObject("updated_at", OffsetDateTime.class), rs.getLong("version"),
                rs.getString("export_ref"), rs.getString("due_ref"));
    }

    private static Requirement requirement(ResultSet rs) throws SQLException {
        return new Requirement(rs.getObject("id", UUID.class), rs.getObject("organization_id", UUID.class),
                rs.getString("country"), rs.getString("ncm_prefix"), CertTipo.valueOf(rs.getString("tipo")),
                rs.getString("level"), rs.getString("issuing_authority"),
                rs.getObject("estimated_processing_days", Integer.class),
                rs.getObject("validity_months", Integer.class), rs.getString("notes"), rs.getString("source"));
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

    private static boolean has(String s) {
        return s != null && !s.isBlank();
    }
}
