package com.eip.modules.integration.application;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.eip.modules.integration.domain.model.Capability;
import com.eip.modules.integration.domain.model.LayerResult;

/** Views e comandos do BFF /bff/integracoes (contrato docs/integrations-government.md). */
public final class IntegrationViews {

    private IntegrationViews() {
    }

    /** Item de status. {@code statusLabel} e {@code authMethodLabel} vem do backend (pt-BR). */
    public record StatusView(String provider, String name, String description, String status, String statusLabel,
            String environment, String authMethod, String authMethodLabel, boolean configured, Instant lastTestAt,
            Integer latencyMs, String message, String dependsOn, List<LayerResult> layers,
            List<Capability> capabilities) {
    }

    /** Credencial mascarada: o segredo nunca sai do backend. */
    public record CredentialView(boolean configured, String environment, String roleType, String clientIdMasked,
            boolean hasSecret, Instant updatedAt, UUID updatedBy) {
    }

    /** Body do PUT /siscomex/credenciais. */
    public record CredentialCommand(String environment, String roleType, String clientId, String clientSecret) {
        @Override
        public String toString() {
            return "CredentialCommand[environment=" + environment + ", roleType=" + roleType + "]";
        }
    }
}