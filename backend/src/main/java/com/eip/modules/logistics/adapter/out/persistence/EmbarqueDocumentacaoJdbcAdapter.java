package com.eip.modules.logistics.adapter.out.persistence;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import com.eip.modules.logistics.domain.port.out.EmbarqueDocumentacaoPort;

/**
 * Adapter JDBC dos vinculos embarque-documento. Executa na transacao do chamador (RLS FORCE) e
 * filtra {@code organization_id} explicitamente; so grava ids (nunca copia dados do documento).
 */
@Repository
class EmbarqueDocumentacaoJdbcAdapter implements EmbarqueDocumentacaoPort {

    private final JdbcTemplate jdbc;

    EmbarqueDocumentacaoJdbcAdapter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void bloquear(UUID org, UUID embarqueId) {
        jdbc.query("SELECT id FROM embarque WHERE organization_id = ? AND id = ? FOR UPDATE",
                rs -> {
                }, org, embarqueId);
    }

    @Override
    public Optional<UUID> packingListDoEmbarque(UUID org, UUID embarqueId) {
        return primeiro("SELECT id FROM packing_list WHERE organization_id = ? AND embarque_id = ?"
                + " ORDER BY created_at, id LIMIT 1", org, embarqueId);
    }

    @Override
    public Optional<UUID> billOfLadingDoEmbarque(UUID org, UUID embarqueId) {
        return primeiro("SELECT id FROM bill_of_lading WHERE organization_id = ? AND embarque_id = ?"
                + " ORDER BY created_at, id LIMIT 1", org, embarqueId);
    }

    @Override
    public Optional<UUID> packingListDaInvoice(UUID org, UUID invoiceId) {
        return primeiro("SELECT id FROM packing_list WHERE organization_id = ? AND invoice_id = ?"
                + " ORDER BY created_at, id LIMIT 1", org, invoiceId);
    }

    @Override
    public void gravar(UUID org, UUID userId, UUID embarqueId, Vinculos v) {
        jdbc.update("UPDATE embarque SET due_id = ?, re_id = ?, invoice_id = ?, packing_list_id = ?,"
                + " certificate_id = ?, bill_of_lading_id = ?, updated_by = ?, updated_at = now()"
                + " WHERE organization_id = ? AND id = ?",
                v.dueId(), v.reId(), v.invoiceId(), v.packingListId(), v.certificateId(),
                v.billOfLadingId(), userId, org, embarqueId);
        // BL e Packing List tambem apontam para o embarque (um de cada por embarque).
        apontar("bill_of_lading", org, embarqueId, v.billOfLadingId());
        apontar("packing_list", org, embarqueId, v.packingListId());
    }

    /** {@code tabela} e uma constante interna (nunca entrada do usuario). */
    private void apontar(String tabela, UUID org, UUID embarqueId, UUID documentoId) {
        if (documentoId == null) {
            jdbc.update("UPDATE " + tabela + " SET embarque_id = NULL WHERE organization_id = ? AND embarque_id = ?",
                    org, embarqueId);
            return;
        }
        jdbc.update("UPDATE " + tabela + " SET embarque_id = NULL WHERE organization_id = ?"
                + " AND embarque_id = ? AND id <> ?", org, embarqueId, documentoId);
        jdbc.update("UPDATE " + tabela + " SET embarque_id = ? WHERE organization_id = ? AND id = ?",
                embarqueId, org, documentoId);
        if ("bill_of_lading".equals(tabela)) {
            // Um BL pertence a um unico embarque: remove o vinculo de outros embarques a este BL.
            jdbc.update("UPDATE embarque SET bill_of_lading_id = NULL WHERE organization_id = ?"
                    + " AND bill_of_lading_id = ? AND id <> ?", org, documentoId, embarqueId);
        }
    }

    private Optional<UUID> primeiro(String sql, UUID org, UUID chave) {
        List<UUID> ids = jdbc.query(sql, (rs, i) -> rs.getObject("id", UUID.class), org, chave);
        return ids.stream().findFirst();
    }
}
