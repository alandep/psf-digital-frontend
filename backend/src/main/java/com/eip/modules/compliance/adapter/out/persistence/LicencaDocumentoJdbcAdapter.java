package com.eip.modules.compliance.adapter.out.persistence;

import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import com.eip.modules.compliance.domain.port.out.LicencaDocumentoPort;

/** Adapter JDBC de {@code licenca_documento} (V73 + V77), na transacao do chamador (RLS FORCE). */
@Repository
class LicencaDocumentoJdbcAdapter implements LicencaDocumentoPort {

    private static final String SELECT = "SELECT id, licenca_id, storage_key, storage_uri, nome, content_type,"
            + " tamanho_bytes, ocr_status, ocr_sugestoes::text AS ocr_sugestoes, enviado_por, enviado_em"
            + " FROM licenca_documento WHERE organization_id = ?";

    private final JdbcTemplate jdbc;

    LicencaDocumentoJdbcAdapter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void inserir(UUID org, Documento d) {
        jdbc.update("INSERT INTO licenca_documento (id, organization_id, licenca_id, storage_key, storage_uri, nome,"
                + " content_type, tamanho_bytes, ocr_status, ocr_sugestoes, enviado_por, enviado_em)"
                + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?, ?)",
                d.id(), org, d.licencaId(), d.storageKey(), d.storageUri(), d.nome(), d.contentType(),
                d.tamanhoBytes(), d.ocrStatus(), d.ocrSugestoes(), d.enviadoPor(), Timestamp.from(d.enviadoEm()));
    }

    @Override
    public List<Documento> listar(UUID org, UUID licencaId) {
        return jdbc.query(SELECT + " AND licenca_id = ? ORDER BY enviado_em, id", (rs, i) -> mapear(rs), org,
                licencaId);
    }

    @Override
    public Optional<Documento> buscar(UUID org, UUID licencaId, UUID docId) {
        return jdbc.query(SELECT + " AND licenca_id = ? AND id = ?", (rs, i) -> mapear(rs), org, licencaId, docId)
                .stream().findFirst();
    }

    @Override
    public void atualizarOcr(UUID org, UUID docId, String ocrStatus, String ocrSugestoes) {
        jdbc.update("UPDATE licenca_documento SET ocr_status = ?, ocr_sugestoes = ?::jsonb"
                + " WHERE organization_id = ? AND id = ?", ocrStatus, ocrSugestoes, org, docId);
    }

    private static Documento mapear(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new Documento(rs.getObject("id", UUID.class), rs.getObject("licenca_id", UUID.class),
                rs.getString("storage_key"), rs.getString("storage_uri"), rs.getString("nome"),
                rs.getString("content_type"), rs.getLong("tamanho_bytes"), rs.getString("ocr_status"),
                rs.getString("ocr_sugestoes"), rs.getObject("enviado_por", UUID.class),
                rs.getTimestamp("enviado_em").toInstant());
    }
}
