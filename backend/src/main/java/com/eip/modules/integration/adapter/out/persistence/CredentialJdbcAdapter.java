package com.eip.modules.integration.adapter.out.persistence;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.eip.modules.integration.domain.model.SiscomexEnvironment;
import com.eip.modules.integration.domain.model.StoredCredential;
import com.eip.modules.integration.domain.port.out.CredentialPort;

import lombok.RequiredArgsConstructor;

/** JDBC da tabela {@code integration_credential} (RLS FORCE). */
@Component
@RequiredArgsConstructor
class CredentialJdbcAdapter implements CredentialPort {

    private static final String SELECT = "select organization_id, environment, role_type, client_id_enc, "
            + "client_secret_enc, client_id_masked, key_version, version, updated_at, updated_by "
            + "from integration_credential where organization_id = ? and provider = 'SISCOMEX'";

    private final TenantJdbc tenant;

    @Override
    public Optional<StoredCredential> find(UUID organizationId) {
        return tenant.inTenant(organizationId, jdbc -> jdbc.query(SELECT, (rs, i) -> new StoredCredential(
                rs.getObject("organization_id", UUID.class),
                SiscomexEnvironment.valueOf(rs.getString("environment")),
                rs.getString("role_type"), rs.getString("client_id_enc"), rs.getString("client_secret_enc"),
                rs.getString("client_id_masked"), rs.getInt("key_version"), rs.getInt("version"),
                rs.getObject("updated_at", OffsetDateTime.class).toInstant(),
                rs.getObject("updated_by", UUID.class)), organizationId).stream().findFirst());
    }

    @Override
    public StoredCredential save(UUID organizationId, SiscomexEnvironment environment, String roleType,
            String clientIdEnc, String clientSecretEnc, String clientIdMasked, int keyVersion, UUID userId) {
        tenant.inTenant(organizationId, jdbc -> jdbc.update("""
                insert into integration_credential (id, organization_id, provider, environment, role_type,
                    client_id_enc, client_secret_enc, client_id_masked, key_version, version, updated_by)
                values (?, ?, 'SISCOMEX', ?, ?, ?, ?, ?, ?, 1, ?)
                on conflict (organization_id, provider) do update set
                    environment = excluded.environment, role_type = excluded.role_type,
                    client_id_enc = excluded.client_id_enc, client_secret_enc = excluded.client_secret_enc,
                    client_id_masked = excluded.client_id_masked, key_version = excluded.key_version,
                    version = integration_credential.version + 1, updated_at = now(),
                    updated_by = excluded.updated_by
                """, UUID.randomUUID(), organizationId, environment.name(), roleType, clientIdEnc,
                clientSecretEnc, clientIdMasked, keyVersion, userId));
        return find(organizationId).orElseThrow();
    }

    @Override
    public boolean delete(UUID organizationId) {
        return tenant.inTenant(organizationId, jdbc -> jdbc.update(
                "delete from integration_credential where organization_id = ? and provider = 'SISCOMEX'",
                organizationId)) > 0;
    }
}
