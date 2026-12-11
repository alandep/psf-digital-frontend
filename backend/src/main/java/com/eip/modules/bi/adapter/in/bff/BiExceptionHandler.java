package com.eip.modules.bi.adapter.in.bff;

import java.util.List;
import java.util.UUID;

import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import com.eip.modules.bi.domain.model.MetricaInvalidaException;
import com.eip.platform.error.ApiError;

/**
 * Translates {@link MetricaInvalidaException} (metric code or parameter outside the
 * Catalogo_Metricas) to HTTP 422 with the offending field in {@code errors}. Handles only this
 * exception type, so every other bi error keeps the global behaviour.
 */
@RestControllerAdvice(basePackages = "com.eip.modules.bi")
@Order(Ordered.HIGHEST_PRECEDENCE)
public class BiExceptionHandler {

    private static final String MDC_CORRELATION_ID = "correlationId";

    @ExceptionHandler(MetricaInvalidaException.class)
    public ResponseEntity<ApiError> handleMetricaInvalida(MetricaInvalidaException ex) {
        String correlationId = MDC.get(MDC_CORRELATION_ID);
        if (correlationId == null) {
            correlationId = UUID.randomUUID().toString();
        }
        ApiError body = ApiError.of(ex.getCode(), ex.getMessage(), correlationId,
                List.of(new ApiError.FieldError(ex.campo(), ex.getCode())));
        return ResponseEntity.status(HttpStatus.UNPROCESSABLE_ENTITY).body(body);
    }
}
