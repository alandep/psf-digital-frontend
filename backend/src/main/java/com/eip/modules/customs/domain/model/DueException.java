package com.eip.modules.customs.domain.model;

/** Erro de negocio da DU-E com codigo estavel e HTTP coerente (sem dependencia de framework). */
public class DueException extends RuntimeException {

    private final String code;
    private final int httpStatus;

    public DueException(String code, String message, int httpStatus) {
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

    public static DueException notFound() {
        return new DueException("DUE_NOT_FOUND", "DU-E não encontrada.", 404);
    }

    public static DueException conflict(String message) {
        return new DueException("DUE_CONFLICT", message, 409);
    }

    public static DueException invalid(String message) {
        return new DueException("VALIDATION_ERROR", message, 400);
    }

    public static DueException unprocessable(String code, String message) {
        return new DueException(code, message, 422);
    }
}
