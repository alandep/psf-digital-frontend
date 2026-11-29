package com.eip.modules.integration.adapter.in.bff;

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

import com.eip.modules.integration.domain.model.IntegrationException;
import com.eip.platform.error.ApiError;

/**
 * Traduz erros do modulo para o envelope padrao {@code {code,message,correlationId,errors}}
 * com o HTTP coerente (429, 403, 502, 503...), restrito aos controllers de integracoes.
 */
@RestControllerAdvice(basePackages = "com.eip.modules.integration")
@Order(Ordered.HIGHEST_PRECEDENCE)
public class IntegracoesExceptionHandler {

    @ExceptionHandler(IntegrationException.class)
    public ResponseEntity<ApiError> handle(IntegrationException ex) {
        return ResponseEntity.status(ex.httpStatus()).body(ApiError.of(ex.code(), ex.getMessage(), correlationId()));
    }

    @ExceptionHandler({MethodArgumentTypeMismatchException.class, MissingServletRequestParameterException.class,
            HttpMessageNotReadableException.class})
    public ResponseEntity<ApiError> handleBadRequest(Exception ex) {
        return ResponseEntity.badRequest().body(ApiError.of("VALIDATION_ERROR",
                "Parâmetros inválidos. Use datas no formato yyyy-MM-dd e informe os campos obrigatórios.",
                correlationId()));
    }

    private static String correlationId() {
        String id = MDC.get("correlationId");
        return id != null ? id : UUID.randomUUID().toString();
    }
}
