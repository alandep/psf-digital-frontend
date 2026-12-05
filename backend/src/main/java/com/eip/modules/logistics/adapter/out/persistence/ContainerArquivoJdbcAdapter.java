package com.eip.modules.logistics.adapter.out.persistence;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import com.eip.modules.logistics.domain.port.out.ContainerArquivoPort;

/** Adapter JDBC dos anexos do container (RLS FORCE; {@code organization_id} filtrado explicitamente). */
@Repository
class ContainerArquivoJdbcAdapter implements ContainerArquivoPort {

    private static final String COLUNAS = "id, container_id, organization_id, doc_kind, file_name, mime, size_bytes,"
            + " storage_key, storage_uri, ocr_json::text AS ocr_json, uploaded_by, uploaded_at";

    private final JdbcTemplate jdbc;

    ContainerArquivoJdbcAdapter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void inserir(Arquivo a) {
        jdbc.update("INSERT INTO container_arquivo (id, container_id, organization_id, doc_kind, file_name, mime,"
                + " size_bytes, storage_key, storage_uri, ocr_json, uploaded_by, uploaded_at)"
                + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?, ?)",
                a.id(), a.containerId(), a.organizationId(), a.docKind(), a.fileName(), a.mime(), a.sizeBytes(),
                a.storageKey(), a.storageUri(), a.ocrJson(), a.uploadedBy(), a.uploadedAt());
    }

    @Override
    public List<Arquivo> listar(UUID org, UUID containerId) {
        return jdbc.query("SELECT " + COLUNAS + " FROM container_arquivo WHERE organization_id = ?"
                + " AND container_id = ? ORDER BY uploaded_at, id", this::map, org, containerId);
    }

    @Override
    public Optional<Arquivo> buscar(UUID org, UUID containerId, UUID arquivoId) {
        return jdbc.query("SELECT " + COLUNAS + " FROM container_arquivo WHERE organization_id = ?"
                + " AND container_id = ? AND id = ?", this::map, org, containerId, arquivoId).stream().findFirst();
    }

    @Override
    public void atualizarOcr(UUID org, UUID arquivoId, String ocrJson) {
        jdbc.update("UPDATE container_arquivo SET ocr_json = ?::jsonb WHERE organization_id = ? AND id = ?",
                ocrJson, org, arquivoId);
    }

    private Arquivo map(ResultSet rs, int row) throws SQLException {
        return new Arquivo(rs.getObject("id", UUID.class), rs.getObject("container_id", UUID.class),
                rs.getObject("organization_id", UUID.class), rs.getString("doc_kind"), rs.getString("file_name"),
                rs.getString("mime"), rs.getLong("size_bytes"), rs.getString("storage_key"),
                rs.getString("storage_uri"), rs.getString("ocr_json"), rs.getObject("uploaded_by", UUID.class),
                rs.getObject("uploaded_at", OffsetDateTime.class));
    }
}
