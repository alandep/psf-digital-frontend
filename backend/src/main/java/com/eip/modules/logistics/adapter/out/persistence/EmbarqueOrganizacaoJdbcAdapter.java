package com.eip.modules.logistics.adapter.out.persistence;

import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import com.eip.modules.logistics.domain.port.out.EmbarqueOrganizacaoPort;

@Repository
class EmbarqueOrganizacaoJdbcAdapter implements EmbarqueOrganizacaoPort {

    private final JdbcTemplate jdbc;

    EmbarqueOrganizacaoJdbcAdapter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public String nome(UUID organizationId) {
        return jdbc.query("SELECT name FROM organization WHERE id = ?", (rs, i) -> rs.getString(1), organizationId)
                .stream().findFirst().orElse("");
    }
}
