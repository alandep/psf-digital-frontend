package com.eip.modules.integration.domain.model;

import java.time.Instant;
import java.util.UUID;

/** Credencial Siscomex como persistida: id e segredo cifrados, id mascarado. */
public record StoredCredential(UUID organizationId, SiscomexEnvironment environment, String roleType,
        String clientIdEnc, String clientSecretEnc, String clientIdMasked, int keyVersion, int version,
        Instant updatedAt, UUID updatedBy) {

    @Override
    public String toString() {
        return "StoredCredential[org=" + organizationId + ", env=" + environment + ", version=" + version + "]";
    }
}
