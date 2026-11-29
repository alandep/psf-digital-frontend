package com.eip.modules.integration.adapter.out.persistence;

import java.sql.Timestamp;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.eip.modules.integration.domain.model.AuthMethod;
import com.eip.modules.integration.domain.model.Capability;
import com.eip.modules.integration.domain.model.CheckResult;
import com.eip.modules.integration.domain.model.IntegrationProvider;
import com.eip.modules.integration.domain.model.IntegrationStatus;
import com.eip.modules.integration.domain.model.LayerResult;
import com.eip.modules.integration.domain.port.out.CheckResultPort;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import lombok.RequiredArgsConstructor;

/** JDBC da tabela {@code integration_check_result} (RLS FORCE; historico sem dado sensivel). */
@Component
@RequiredArgsConstructor
class CheckResultJdbcAdapter implements CheckResultPort {

    private final TenantJdbc tenant;
    private final ObjectMapper mapper;

    @Override
    public void save(UUID organizationId, CheckResult r) {
        String layers = json(r.layers());
        String capabilities = json(r.capabilities());
        tenant.inTenant(organizationId, jdbc -> jdbc.update("""
                insert into integration_check_result (id, organization_id, provider, status, environment,
                    auth_method, latency_ms, message, layers, capabilities, credential_version, tested_at, tested_by)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?::jsonb, ?, ?, ?)
                """, UUID.randomUUID(), organizationId, r.provider().name(), r.status().name(), r.environment(),
                r.authMethod() == null ? null : r.authMethod().name(), r.latencyMs(), r.message(), layers,
                capabilities, r.credentialVersion(), Timestamp.from(r.testedAt()), r.testedBy()));
    }

    @Override
    public Optional<CheckResult> latest(UUID organizationId, IntegrationProvider provider) {
        return tenant.inTenant(organizationId, jdbc -> jdbc.query("""
                select provider, status, environment, auth_method, latency_ms, message, layers::text as layers,
                       capabilities::text as capabilities, credential_version, tested_at, tested_by
                  from integration_check_result
                 where organization_id = ? and provider = ?
                 order by tested_at desc limit 1
                """, (rs, i) -> new CheckResult(IntegrationProvider.valueOf(rs.getString("provider")),
                IntegrationStatus.valueOf(rs.getString("status")), rs.getString("environment"),
                rs.getString("auth_method") == null ? null : AuthMethod.valueOf(rs.getString("auth_method")),
                (Integer) rs.getObject("latency_ms"), rs.getString("message"),
                read(rs.getString("layers"), new TypeReference<List<LayerResult>>() { }),
                read(rs.getString("capabilities"), new TypeReference<List<Capability>>() { }),
                (Integer) rs.getObject("credential_version"),
                rs.getObject("tested_at", OffsetDateTime.class).toInstant(),
                rs.getObject("tested_by", UUID.class)), organizationId, provider.name()).stream().findFirst());
    }

    private String json(Object o) {
        try {
            return mapper.writeValueAsString(o);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Falha ao serializar resultado de teste", ex);
        }
    }

    private <T> T read(String s, TypeReference<T> type) {
        try {
            return mapper.readValue(s, type);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Resultado de teste armazenado e invalido", ex);
        }
    }
}
