package com.eip.modules.integration.domain.model;

import java.util.Locale;

/** Provedores governamentais cobertos pelo modulo. */
public enum IntegrationProvider {
    SISCOMEX("Portal Único Siscomex", "DU-E, LPCO e tratamento administrativo", AuthMethod.CHAVE_ACESSO, null),
    MAPA("MAPA", "Tratamento administrativo agropecuário (LPCO) via Portal Único", AuthMethod.VIA_PORTAL_UNICO, "SISCOMEX"),
    BACEN("Banco Central do Brasil", "Cotações PTAX e moedas", AuthMethod.PUBLICA, null);

    private final String displayName;
    private final String description;
    private final AuthMethod authMethod;
    private final String dependsOn;

    IntegrationProvider(String displayName, String description, AuthMethod authMethod, String dependsOn) {
        this.displayName = displayName;
        this.description = description;
        this.authMethod = authMethod;
        this.dependsOn = dependsOn;
    }

    public String displayName() {
        return displayName;
    }

    public String description() {
        return description;
    }

    public AuthMethod authMethod() {
        return authMethod;
    }

    /** @return provider this one depends on (name), or {@code null}. */
    public String dependsOn() {
        return dependsOn;
    }

    /** Resolves a URL path segment ({@code siscomex}, {@code mapa}, {@code bacen}). */
    public static IntegrationProvider fromPath(String segment) {
        if (segment == null) {
            throw IntegrationException.validation("Provedor não informado.");
        }
        try {
            return valueOf(segment.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw IntegrationException.validation("Provedor desconhecido: use siscomex, mapa ou bacen.");
        }
    }
}