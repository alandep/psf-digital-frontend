package com.eip.modules.integration.domain.model;

/**
 * Erro do modulo de integracoes, mapeado para o envelope padrao
 * {@code {code,message,correlationId,errors}} com HTTP coerente. A mensagem
 * nunca contem segredo, JWT ou CSRF.
 */
public class IntegrationException extends RuntimeException {

    private final String code;
    private final int httpStatus;
    private final Integer upstreamHttp;

    public IntegrationException(String code, int httpStatus, String message) {
        this(code, httpStatus, message, null);
    }

    public IntegrationException(String code, int httpStatus, String message, Integer upstreamHttp) {
        super(message);
        this.code = code;
        this.httpStatus = httpStatus;
        this.upstreamHttp = upstreamHttp;
    }

    /** Falha ao falar com o orgao: code = nome do status, HTTP conforme {@link IntegrationStatus#httpStatus()}. */
    public static IntegrationException upstream(IntegrationStatus status, String message) {
        return new IntegrationException(status.name(), status.httpStatus(), message, null);
    }

    /** Como {@link #upstream(IntegrationStatus, String)}, guardando o HTTP recebido do orgao. */
    public static IntegrationException upstream(IntegrationStatus status, String message, Integer upstreamHttp) {
        return new IntegrationException(status.name(), status.httpStatus(), message, upstreamHttp);
    }

    public static IntegrationException validation(String message) {
        return new IntegrationException("VALIDATION_ERROR", 400, message, null);
    }

    public static IntegrationException notFound(String code, String message) {
        return new IntegrationException(code, 404, message, null);
    }

    public String code() {
        return code;
    }

    public int httpStatus() {
        return httpStatus;
    }

    /** @return HTTP devolvido pelo orgao, quando houve resposta. */
    public Integer upstreamHttp() {
        return upstreamHttp;
    }
}
