package com.eip.modules.integration.api;

import java.time.Instant;
import java.util.UUID;

/** Consulta (somente leitura) de uma DU-E oficial no Portal Unico Siscomex. */
public interface DueLookupApi {

    /**
     * @throws LookupException quando a consulta falha (credencial ausente, recusa do orgao, indisponibilidade...)
     */
    LookupResult due(UUID org, UUID user, String ip, String numero);

    /** {@code json} e o JSON oficial sem reestruturacao (pode ser nulo se o orgao respondeu sem corpo). */
    record LookupResult(int httpStatus, Instant consultedAt, String environment, String json) {
    }

    /** Erro da consulta, com codigo estavel e HTTP coerente; a mensagem nunca contem segredos. */
    class LookupException extends RuntimeException {

        private final String code;
        private final int httpStatus;

        public LookupException(String code, int httpStatus, String message) {
            super(message);
            this.code = code;
            this.httpStatus = httpStatus;
        }

        public String code() {
            return code;
        }

        public int httpStatus() {
            return httpStatus;
        }
    }
}
