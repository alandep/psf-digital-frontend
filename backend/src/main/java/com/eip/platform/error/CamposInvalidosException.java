package com.eip.platform.error;

import java.util.LinkedHashMap;
import java.util.Map;

/** Erros de validacao por campo (HTTP 422 com {@code errors[{field, message}]}). */
public class CamposInvalidosException extends RuntimeException {

    private final Map<String, String> erros;

    public CamposInvalidosException(Map<String, String> erros) {
        super("Dados inv\u00e1lidos.");
        this.erros = new LinkedHashMap<>(erros);
    }

    public Map<String, String> erros() {
        return java.util.Collections.unmodifiableMap(erros);
    }
}
