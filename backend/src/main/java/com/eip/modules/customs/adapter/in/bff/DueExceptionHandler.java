package com.eip.modules.customs.adapter.in.bff;

import java.util.UUID;

import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import com.eip.modules.customs.domain.model.DueException;
import com.eip.platform.error.ApiError;

/** Traduz erros da DU-E para o envelope padrao, restrito ao modulo customs. */
@RestControllerAdvice(basePackages = "com.eip.modules.customs")
@Order(Ordered.HIGHEST_PRECEDENCE)
public class DueExceptionHandler {

    @ExceptionHandler(DueException.class)
    public ResponseEntity<ApiError> handle(DueException ex) {
        return ResponseEntity.status(ex.httpStatus()).body(ApiError.of(ex.code(), ex.getMessage(), correlationId()));
    }

    @ExceptionHandler({MethodArgumentTypeMismatchException.class, MissingServletRequestParameterException.class,
            HttpMessageNotReadableException.class})
    public ResponseEntity<ApiError> handleBadRequest(Exception ex) {
        return ResponseEntity.badRequest().body(ApiError.of("VALIDATION_ERROR",
                "Parâmetros inválidos. Use identificadores UUID, datas yyyy-MM-dd e corpo JSON válido.",
                correlationId()));
    }

    private static String correlationId() {
        String id = MDC.get("correlationId");
        return id != null ? id : UUID.randomUUID().toString();
    }
}
