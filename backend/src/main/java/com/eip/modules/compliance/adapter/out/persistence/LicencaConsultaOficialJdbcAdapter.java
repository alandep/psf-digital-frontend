package com.eip.modules.compliance.adapter.out.persistence;

import java.sql.Timestamp;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import com.eip.modules.compliance.domain.port.out.LicencaConsultaOficialPort;

/** Adapter JDBC de {@code licenca_consulta_oficial} (V75), na transacao do chamador (RLS FORCE). */
@Repository
class LicencaConsultaOficialJdbcAdapter implements LicencaConsultaOficialPort {

    private final JdbcTemplate jdbc;

    LicencaConsultaOficialJdbcAdapter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<Consulta> buscar(UUID org, UUID licencaId) {
        return jdbc.query("SELECT payload::text, fonte, ambiente, queried_at FROM licenca_consulta_oficial"
                + " WHERE organization_id = ? AND licenca_id = ?",
                (rs, i) -> new Consulta(rs.getString(1), rs.getString(2), rs.getString(3),
                        rs.getTimestamp(4).toInstant()),
                org, licencaId).stream().findFirst();
    }

    @Override
    public void gravar(UUID org, UUID licencaId, Consulta c) {
        jdbc.update("INSERT INTO licenca_consulta_oficial (licenca_id, organization_id, payload, fonte, ambiente,"
                + " queried_at) VALUES (?, ?, ?::jsonb, ?, ?, ?)"
                + " ON CONFLICT (licenca_id) DO UPDATE SET payload = EXCLUDED.payload, fonte = EXCLUDED.fonte,"
                + " ambiente = EXCLUDED.ambiente, queried_at = EXCLUDED.queried_at"
                + " WHERE licenca_consulta_oficial.organization_id = EXCLUDED.organization_id",
                licencaId, org, c.payload(), c.fonte(), c.ambiente(), Timestamp.from(c.queriedAt()));
    }
}
