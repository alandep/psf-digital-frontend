package com.eip.modules.integration.domain.model;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Resultado persistido de um teste de integracao. Nao contem dado sensivel.
 *
 * @param credentialVersion versao da credencial testada ({@code null} para BACEN)
 */
public record CheckResult(IntegrationProvider provider, IntegrationStatus status, String environment,
        AuthMethod authMethod, Integer latencyMs, String message, List<LayerResult> layers,
        List<Capability> capabilities, Integer credentialVersion, Instant testedAt, UUID testedBy) {

    public CheckResult {
        layers = layers == null ? List.of() : List.copyOf(layers);
        capabilities = capabilities == null ? List.of() : List.copyOf(capabilities);
    }
}