package com.eip.modules.logistics.domain.model;

import java.util.List;

/**
 * Erro de negocio do modulo logistics com codigo estavel e HTTP coerente
 * (422, 409, 403, 404), sem dependencia de framework.
 */
public class LogisticsException extends RuntimeException {

    private final String code;
    private final int httpStatus;
    private final transient List<FieldIssue> errors;

    /** Problema associado a um campo do formulario. */
    public record FieldIssue(String field, String message) {
    }

    public LogisticsException(String code, String message, int httpStatus) {
        this(code, message, httpStatus, List.of());
    }

    public LogisticsException(String code, String message, int httpStatus, List<FieldIssue> errors) {
        super(message);
        this.code = code;
        this.httpStatus = httpStatus;
        this.errors = errors == null ? List.of() : List.copyOf(errors);
    }

    public String code() {
        return code;
    }

    public int httpStatus() {
        return httpStatus;
    }

    public List<FieldIssue> errors() {
        return errors;
    }

    public static LogisticsException notFound(String code, String message) {
        return new LogisticsException(code, message, 404);
    }

    public static LogisticsException conflict(String code, String message) {
        return new LogisticsException(code, message, 409);
    }

    public static LogisticsException forbidden(String message) {
        return new LogisticsException("ACCESS_DENIED", message, 403);
    }

    public static LogisticsException unprocessable(String code, String message) {
        return new LogisticsException(code, message, 422);
    }

    public static LogisticsException unprocessable(String code, String message, List<FieldIssue> errors) {
        return new LogisticsException(code, message, 422, errors);
    }

    public static LogisticsException unprocessable(String code, String field, String message) {
        return new LogisticsException(code, message, 422, List.of(new FieldIssue(field, message)));
    }
}
