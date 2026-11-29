package com.eip.modules.integration.domain.port.out;

import com.eip.modules.integration.domain.model.SiscomexEnvironment;

/**
 * Cliente HTTP do Portal Unico (somente leitura + autenticacao). Respostas HTTP
 * (inclusive 4xx/5xx) voltam como valor; falhas de transporte lancam
 * {@code IntegrationException} (TIMEOUT ou UNAVAILABLE).
 */
public interface SiscomexPort {

    /** Resposta de autenticacao: {@code jwt}/{@code csrf} so vem preenchidos em 200. */
    record AuthResponse(int status, String jwt, String csrf, String body) {
        @Override
        public String toString() {
            return "AuthResponse[status=" + status + "]";
        }
    }

    /** Resposta de chamada autenticada; {@code csrf} e o novo X-CSRF-Token, se enviado. */
    record ApiResponse(int status, String body, String csrf) {
    }

    /** POST /portal/api/autenticar/chave-acesso com Client-Id, Client-Secret e Role-Type. */
    AuthResponse authenticate(SiscomexEnvironment env, String roleType, String clientId, String clientSecret);

    /** Mesma rota sem headers: 422 prova que o portal esta acessivel. */
    ApiResponse probe(SiscomexEnvironment env);

    /** GET autenticado (Authorization = JWT cru, sem Bearer, e X-CSRF-Token). */
    ApiResponse get(SiscomexEnvironment env, String path, String jwt, String csrf);
}