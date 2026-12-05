package com.eip.modules.compliance.adapter.in.bff;

import java.util.List;
import java.util.UUID;

import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

import com.eip.modules.compliance.domain.model.ComplianceException;

/**
 * Traduz erros do modulo compliance para o envelope
 * {@code {code,message,correlationId,errors:[{field,message}]}} (422, 409, 403, 404), restrito ao
 * pacote compliance. Mesmo padrao do {@code LogisticsExceptionHandler}.
 *
 * <p>Validacao de bean ({@code @Valid}) responde 422 neste modulo, em vez do 400 do handler global.
 */
@RestControllerAdvice(basePackages = "com.eip.modules.compliance")
@Order(Ordered.HIGHEST_PRECEDENCE)
public class ComplianceExceptionHandler {

    /** Envelope de erro do modulo compliance. */
    public record Envelope(String code, String message, String correlationId, List<Issue> errors) {
    }

    /** Erro de campo do envelope. */
    public record Issue(String field, String message) {
    }

    @ExceptionHandler(ComplianceException.class)
    public ResponseEntity<Envelope> handle(ComplianceException ex) {
        List<Issue> issues = ex.errors().stream()
                .map(e -> new Issue(e.field(), e.message())).toList();
        return ResponseEntity.status(ex.httpStatus())
                .body(new Envelope(ex.code(), ex.getMessage(), correlationId(), issues));
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<Envelope> handleAccessDenied(AccessDeniedException ex) {
        return ResponseEntity.status(403)
                .body(new Envelope("ACCESS_DENIED", "Acesso negado", correlationId(), List.of()));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Envelope> handleValidation(MethodArgumentNotValidException ex) {
        List<Issue> issues = ex.getBindingResult().getFieldErrors().stream()
                .map(f -> new Issue(f.getField(), f.getDefaultMessage())).toList();
        return ResponseEntity.status(422)
                .body(new Envelope("VALIDATION_ERROR", "Dados inválidos.", correlationId(), issues));
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<Envelope> handleTooLarge(MaxUploadSizeExceededException ex) {
        String msg = "O arquivo excede o limite de 15 MB.";
        return ResponseEntity.status(422).body(new Envelope("VALIDATION_ERROR", msg, correlationId(),
                List.of(new Issue("file", msg))));
    }

    private static String correlationId() {
        String id = MDC.get("correlationId");
        return id != null ? id : UUID.randomUUID().toString();
    }
}
