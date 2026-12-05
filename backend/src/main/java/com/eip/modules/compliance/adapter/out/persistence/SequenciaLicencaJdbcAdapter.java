package com.eip.modules.compliance.adapter.out.persistence;

import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import com.eip.modules.compliance.domain.port.out.SequenciaLicencaPort;

/**
 * Adapter JDBC de {@code licenca_numero_sequence} (V69). Incremento atomico por
 * {@code INSERT ... ON CONFLICT DO UPDATE ... RETURNING}; executa na transacao do chamador (RLS FORCE).
 */
@Repository
class SequenciaLicencaJdbcAdapter implements SequenciaLicencaPort {

    private final JdbcTemplate jdbc;

    SequenciaLicencaJdbcAdapter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public long proximo(UUID organizationId, int ano) {
        Long n = jdbc.queryForObject("INSERT INTO licenca_numero_sequence (organization_id, ano, ultimo_valor)"
                + " VALUES (?, ?, 1) ON CONFLICT (organization_id, ano) DO UPDATE SET ultimo_valor ="
                + " licenca_numero_sequence.ultimo_valor + 1 RETURNING ultimo_valor", Long.class,
                organizationId, ano);
        if (n == null) {
            throw new IllegalStateException("Sequencia de licenca sem retorno");
        }
        return n;
    }
}
