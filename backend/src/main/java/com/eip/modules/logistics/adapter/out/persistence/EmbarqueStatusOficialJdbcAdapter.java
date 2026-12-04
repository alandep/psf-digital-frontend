package com.eip.modules.logistics.adapter.out.persistence;

import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import com.eip.modules.logistics.domain.port.out.EmbarqueStatusOficialCachePort;

/**
 * Adapter JDBC do cache regulatorio ({@code embarque_regulatory_status}, V55). Executa na
 * transacao do chamador (RLS FORCE por {@code organization_id}); o filtro de organizacao tambem
 * e explicito.
 */
@Repository
class EmbarqueStatusOficialJdbcAdapter implements EmbarqueStatusOficialCachePort {

    private final JdbcTemplate jdbc;

    EmbarqueStatusOficialJdbcAdapter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<Entrada> buscar(UUID org, UUID embarqueId, String kind) {
        List<Entrada> rows = jdbc.query("SELECT payload::text AS payload, source, queried_at"
                + " FROM embarque_regulatory_status WHERE organization_id = ? AND embarque_id = ? AND kind = ?",
                (rs, i) -> new Entrada(rs.getString("payload"), rs.getString("source"),
                        rs.getTimestamp("queried_at").toInstant()),
                org, embarqueId, kind);
        return rows.stream().findFirst();
    }

    @Override
    public void gravar(UUID org, UUID embarqueId, String kind, Entrada e) {
        jdbc.update("INSERT INTO embarque_regulatory_status (embarque_id, organization_id, kind, payload, source,"
                + " queried_at) VALUES (?, ?, ?, ?::jsonb, ?, ?)"
                + " ON CONFLICT (embarque_id, kind) DO UPDATE SET payload = EXCLUDED.payload,"
                + " source = EXCLUDED.source, queried_at = EXCLUDED.queried_at"
                + " WHERE embarque_regulatory_status.organization_id = EXCLUDED.organization_id",
                embarqueId, org, kind, e.payload(), e.source(), Timestamp.from(e.queriedAt()));
    }
}
