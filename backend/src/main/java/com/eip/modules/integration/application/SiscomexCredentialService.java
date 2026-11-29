package com.eip.modules.integration.application;

import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

import org.springframework.stereotype.Service;

import com.eip.modules.integration.application.IntegrationViews.CredentialCommand;
import com.eip.modules.integration.application.IntegrationViews.CredentialView;
import com.eip.modules.integration.domain.model.IntegrationException;
import com.eip.modules.integration.domain.model.SiscomexEnvironment;
import com.eip.modules.integration.domain.model.StoredCredential;
import com.eip.modules.integration.domain.port.out.CredentialPort;
import com.eip.modules.integration.domain.port.out.SecurityAuditPort;

import lombok.RequiredArgsConstructor;

/**
 * Credencial Siscomex da organizacao: salvar (cifrada), consultar mascarada e
 * remover. Salvar/remover invalidam a sessao em cache e sao auditados (sem segredo).
 */
@Service
@RequiredArgsConstructor
public class SiscomexCredentialService {

    public static final String EVENT_SAVED = "INTEGRATION_CREDENTIAL_SAVED";
    public static final String EVENT_REMOVED = "INTEGRATION_CREDENTIAL_REMOVED";

    private static final Pattern ROLE = Pattern.compile("^[A-Z0-9_]{2,40}$");

    private final CredentialPort credentials;
    private final IntegrationSecretCipher cipher;
    private final SiscomexTokenManager tokens;
    private final SecurityAuditPort audit;

    public CredentialView view(UUID organizationId) {
        return credentials.find(organizationId).map(SiscomexCredentialService::toView)
                .orElse(new CredentialView(false, null, null, null, false, null, null));
    }

    public CredentialView save(UUID organizationId, UUID userId, String ip, CredentialCommand cmd) {
        if (cmd == null) {
            throw IntegrationException.validation("Informe os dados da credencial.");
        }
        SiscomexEnvironment env = parseEnvironment(cmd.environment());
        String role = cmd.roleType() == null ? "" : cmd.roleType().trim().toUpperCase(Locale.ROOT);
        if (!ROLE.matcher(role).matches()) {
            throw IntegrationException.validation("Perfil (roleType) inválido.");
        }
        String clientId = cmd.clientId() == null ? "" : cmd.clientId().trim();
        String secret = cmd.clientSecret() == null ? "" : cmd.clientSecret().trim();
        if (clientId.isEmpty() || clientId.length() > 200) {
            throw IntegrationException.validation("clientId é obrigatório (até 200 caracteres).");
        }
        if (secret.isEmpty() || secret.length() > 500) {
            throw IntegrationException.validation("clientSecret é obrigatório (até 500 caracteres).");
        }
        StoredCredential saved = credentials.save(organizationId, env, role, cipher.encrypt(clientId),
                cipher.encrypt(secret), mask(clientId), cipher.keyVersion(), userId);
        tokens.invalidate(organizationId);
        audit.record(userId, organizationId, EVENT_SAVED, ip);
        return toView(saved);
    }

    public void delete(UUID organizationId, UUID userId, String ip) {
        credentials.delete(organizationId);
        tokens.invalidate(organizationId);
        audit.record(userId, organizationId, EVENT_REMOVED, ip);
    }

    /** Credencial decifrada, so para uso em chamadas ao Portal (nunca devolver ao cliente). */
    public Optional<SiscomexAccess> access(UUID organizationId) {
        return credentials.find(organizationId).map(c -> new SiscomexAccess(organizationId, c.version(),
                c.environment(), c.roleType(), cipher.decrypt(c.clientIdEnc()), cipher.decrypt(c.clientSecretEnc())));
    }

    /** Ex.: {@code ab••••yz}; ids curtos viram apenas pontos. */
    static String mask(String clientId) {
        if (clientId.length() <= 6) {
            return "••••";
        }
        return clientId.substring(0, 2) + "••••" + clientId.substring(clientId.length() - 2);
    }

    private static SiscomexEnvironment parseEnvironment(String value) {
        try {
            return SiscomexEnvironment.valueOf(value == null ? "" : value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw IntegrationException.validation("Ambiente inválido: use PRODUCTION ou VALIDATION.");
        }
    }

    private static CredentialView toView(StoredCredential c) {
        return new CredentialView(true, c.environment().name(), c.roleType(), c.clientIdMasked(), true,
                c.updatedAt(), c.updatedBy());
    }
}
