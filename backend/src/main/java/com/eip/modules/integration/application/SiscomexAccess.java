package com.eip.modules.integration.application;

import java.util.UUID;

import com.eip.modules.integration.domain.model.SiscomexEnvironment;

/** Credencial Siscomex decifrada, em memoria apenas durante uma chamada. */
public record SiscomexAccess(UUID organizationId, int version, SiscomexEnvironment environment,
        String roleType, String clientId, String clientSecret) {

    @Override
    public String toString() {
        return "SiscomexAccess[org=" + organizationId + ", version=" + version + ", env=" + environment
                + ", role=" + roleType + "]";
    }
}