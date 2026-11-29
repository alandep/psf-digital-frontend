package com.eip.modules.integration.domain.model;

/** Forma de autenticacao usada contra o orgao. */
public enum AuthMethod {
    CHAVE_ACESSO("Chaves de acesso"),
    VIA_PORTAL_UNICO("Via Portal Único"),
    PUBLICA("API pública");

    private final String label;

    AuthMethod(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
