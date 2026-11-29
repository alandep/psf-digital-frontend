package com.eip.modules.integration.application;

import com.eip.modules.integration.domain.model.IntegrationStatus;

/** Mapeamento HTTP do Portal Unico para {@link IntegrationStatus}. */
public final class SiscomexStatusMapper {

    private SiscomexStatusMapper() {
    }

    /**
     * Resposta de {@code POST /autenticar/chave-acesso}. 200 = autenticado;
     * 401/422 = credencial ou perfil recusado; 403 = sem permissao; 429 = limite;
     * 5xx = portal indisponivel.
     */
    public static IntegrationStatus forAuthentication(int http) {
        if (http == 200) {
            return IntegrationStatus.CONNECTED;
        }
        if (http == 403) {
            return IntegrationStatus.UNAUTHORIZED;
        }
        if (http == 429) {
            return IntegrationStatus.RATE_LIMITED;
        }
        if (http >= 500) {
            return IntegrationStatus.UNAVAILABLE;
        }
        return IntegrationStatus.INVALID_CREDENTIALS;
    }

    /**
     * Resposta de uma consulta autenticada (GET). 2xx = ok; 401 (mesmo apos
     * reautenticar) = credencial invalida; 403 = sem permissao; 429 = limite;
     * 5xx = indisponivel; demais 4xx = {@code PARTIAL_SUPPORT} (autenticou e tem
     * acesso, mas a consulta nao respondeu como esperado).
     */
    public static IntegrationStatus forQuery(int http) {
        if (http >= 200 && http < 300) {
            return IntegrationStatus.CONNECTED;
        }
        if (http == 401) {
            return IntegrationStatus.INVALID_CREDENTIALS;
        }
        if (http == 403) {
            return IntegrationStatus.UNAUTHORIZED;
        }
        if (http == 429) {
            return IntegrationStatus.RATE_LIMITED;
        }
        if (http >= 500) {
            return IntegrationStatus.UNAVAILABLE;
        }
        return IntegrationStatus.PARTIAL_SUPPORT;
    }
}