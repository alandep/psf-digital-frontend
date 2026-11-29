package com.eip.modules.integration.domain.model;

/**
 * Status de uma integracao. O rotulo pt-BR e definido aqui (backend) e consumido
 * pelo frontend. {@link #httpStatus()} e o HTTP devolvido quando uma consulta ao
 * orgao falha com este status (nunca 200 enganoso).
 */
public enum IntegrationStatus {
    CONNECTED("Conectado", 200),
    NOT_CONFIGURED("Não configurado", 422),
    NOT_TESTED("Não testado", 422),
    INVALID_CREDENTIALS("Credenciais inválidas", 502),
    UNAUTHORIZED("Sem permissão", 403),
    EXPIRED("Certificado expirado", 502),
    UNAVAILABLE("Indisponível", 503),
    TIMEOUT("Tempo esgotado", 503),
    RATE_LIMITED("Limite atingido", 429),
    PARTIAL_SUPPORT("Suporte parcial", 200);

    private final String label;
    private final int httpStatus;

    IntegrationStatus(String label, int httpStatus) {
        this.label = label;
        this.httpStatus = httpStatus;
    }

    public String label() {
        return label;
    }

    public int httpStatus() {
        return httpStatus;
    }
}