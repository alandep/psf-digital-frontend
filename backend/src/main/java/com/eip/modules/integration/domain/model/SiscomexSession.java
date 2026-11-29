package com.eip.modules.integration.domain.model;

import java.time.Instant;

/** Sessao autenticada no Portal Unico (JWT cru + CSRF). Nunca logar nem serializar. */
public record SiscomexSession(String jwt, String csrf, Instant authenticatedAt) {

    @Override
    public String toString() {
        return "SiscomexSession[authenticatedAt=" + authenticatedAt + "]";
    }

    public SiscomexSession withCsrf(String newCsrf) {
        return new SiscomexSession(jwt, newCsrf, authenticatedAt);
    }
}
