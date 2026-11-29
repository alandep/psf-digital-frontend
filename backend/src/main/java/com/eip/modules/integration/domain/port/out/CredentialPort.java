package com.eip.modules.integration.domain.port.out;

import java.util.Optional;
import java.util.UUID;

import com.eip.modules.integration.domain.model.SiscomexEnvironment;
import com.eip.modules.integration.domain.model.StoredCredential;

/** Persistencia da credencial Siscomex (uma por organizacao). */
public interface CredentialPort {

    Optional<StoredCredential> find(UUID organizationId);

    /** Insere ou substitui; a versao da credencial sobe +1 a cada gravacao. */
    StoredCredential save(UUID organizationId, SiscomexEnvironment environment, String roleType,
            String clientIdEnc, String clientSecretEnc, String clientIdMasked, int keyVersion, UUID userId);

    /** @return se havia credencial. */
    boolean delete(UUID organizationId);
}