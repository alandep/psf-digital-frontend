package com.eip.modules.compliance.domain.model;

import java.util.List;

/**
 * Erro de negocio do modulo compliance com codigo estavel e HTTP coerente
 * (422, 409, 403, 404), sem dependencia de framework.
 */
public class ComplianceException extends RuntimeException {

    private final String code;
    private final int httpStatus;
    private final transient List<FieldIssue> errors;

    /** Problema associado a um campo do formulario. */
    public record FieldIssue(String field, String message) {
    }

    public ComplianceException(String code, String message, int httpStatus) {
        this(code, message, httpStatus, List.of());
    }

    public ComplianceException(String code, String message, int httpStatus, List<FieldIssue> errors) {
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

    public static ComplianceException notFound(String code, String message) {
        return new ComplianceException(code, message, 404);
    }

    public static ComplianceException conflict(String code, String message) {
        return new ComplianceException(code, message, 409);
    }

    public static ComplianceException forbidden(String message) {
        return new ComplianceException("ACCESS_DENIED", message, 403);
    }

    public static ComplianceException unprocessable(String code, String message) {
        return new ComplianceException(code, message, 422);
    }

    public static ComplianceException unprocessable(String code, String message, List<FieldIssue> errors) {
        return new ComplianceException(code, message, 422, errors);
    }

    public static ComplianceException unprocessable(String code, String field, String message) {
        return new ComplianceException(code, message, 422, List.of(new FieldIssue(field, message)));
    }
}
