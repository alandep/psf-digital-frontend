package com.eip.modules.logistics.adapter.out.persistence;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import com.eip.modules.logistics.domain.port.out.EmbarqueArquivoPort;
import com.eip.modules.logistics.domain.port.out.EmbarqueEscritaPort.Cadastro;

/**
 * Adapter JDBC dos anexos do embarque. Executa na transacao do chamador (RLS FORCE) e filtra
 * {@code organization_id} explicitamente.
 */
@Repository
class EmbarqueArquivoJdbcAdapter implements EmbarqueArquivoPort {

    /** Tabela e expressao do nome por cadastro (constantes internas, nunca entrada do usuario). */
    private static final Map<Cadastro, String[]> NOMES = Map.of(
            Cadastro.CLIENTE, new String[] {"customer", "name"},
            Cadastro.PORTO, new String[] {"porto", "name"},
            Cadastro.NAVIO, new String[] {"navio", "name"},
            Cadastro.PRODUTO, new String[] {"product", "COALESCE(NULLIF(name, ''), description)"});

    private static final String COLUNAS = "id, embarque_id, organization_id, doc_kind, file_name, mime, size_bytes,"
            + " storage_key, storage_uri, ocr_json::text AS ocr_json, uploaded_by, uploaded_at";

    private final JdbcTemplate jdbc;

    EmbarqueArquivoJdbcAdapter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void inserir(Arquivo a) {
        jdbc.update("INSERT INTO embarque_arquivo (id, embarque_id, organization_id, doc_kind, file_name, mime,"
                + " size_bytes, storage_key, storage_uri, ocr_json, uploaded_by, uploaded_at)"
                + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?, ?)",
                a.id(), a.embarqueId(), a.organizationId(), a.docKind(), a.fileName(), a.mime(), a.sizeBytes(),
                a.storageKey(), a.storageUri(), a.ocrJson(), a.uploadedBy(), a.uploadedAt());
    }

    @Override
    public List<Arquivo> listar(UUID org, UUID embarqueId) {
        return jdbc.query("SELECT " + COLUNAS + " FROM embarque_arquivo WHERE organization_id = ?"
                + " AND embarque_id = ? ORDER BY uploaded_at, id", this::map, org, embarqueId);
    }

    @Override
    public Optional<Arquivo> buscar(UUID org, UUID embarqueId, UUID arquivoId) {
        return jdbc.query("SELECT " + COLUNAS + " FROM embarque_arquivo WHERE organization_id = ?"
                + " AND embarque_id = ? AND id = ?", this::map, org, embarqueId, arquivoId).stream().findFirst();
    }

    @Override
    public void atualizarOcr(UUID org, UUID arquivoId, String ocrJson) {
        jdbc.update("UPDATE embarque_arquivo SET ocr_json = ?::jsonb WHERE organization_id = ? AND id = ?",
                ocrJson, org, arquivoId);
    }

    @Override
    public List<UUID> idsPorNome(UUID org, Cadastro cadastro, String nome) {
        String[] t = NOMES.get(cadastro);
        if (t == null || nome == null || nome.isBlank()) {
            return List.of();
        }
        return jdbc.query("SELECT id FROM " + t[0] + " WHERE organization_id = ? AND lower(btrim(" + t[1]
                + ")) = lower(btrim(?)) ORDER BY id", (rs, i) -> rs.getObject("id", UUID.class), org, nome);
    }

    @Override
    public Optional<String> nomeDe(UUID org, Cadastro cadastro, UUID id) {
        String[] t = NOMES.get(cadastro);
        if (t == null || id == null) {
            return Optional.empty();
        }
        return jdbc.query("SELECT " + t[1] + " AS nome FROM " + t[0] + " WHERE organization_id = ? AND id = ?",
                (rs, i) -> rs.getString("nome"), org, id).stream().findFirst();
    }

    private Arquivo map(ResultSet rs, int row) throws SQLException {
        return new Arquivo(rs.getObject("id", UUID.class), rs.getObject("embarque_id", UUID.class),
                rs.getObject("organization_id", UUID.class), rs.getString("doc_kind"), rs.getString("file_name"),
                rs.getString("mime"), rs.getLong("size_bytes"), rs.getString("storage_key"),
                rs.getString("storage_uri"), rs.getString("ocr_json"), rs.getObject("uploaded_by", UUID.class),
                rs.getObject("uploaded_at", OffsetDateTime.class));
    }
}
