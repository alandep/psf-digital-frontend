package com.eip.modules.compliance.adapter.out.persistence;

import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import com.eip.modules.compliance.domain.port.out.TenantNomePort;

@Repository
class TenantNomeJdbcAdapter implements TenantNomePort {

    private final JdbcTemplate jdbc;

    TenantNomeJdbcAdapter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public String nome(UUID organizationId) {
        return jdbc.query("SELECT name FROM organization WHERE id = ?", (rs, i) -> rs.getString(1), organizationId)
                .stream().findFirst().orElse("");
    }
}
