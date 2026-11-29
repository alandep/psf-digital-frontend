package com.eip.modules.integration.domain.model;

/** Resultado de uma camada; {@code ok} nulo = camada nao executada. */
public record LayerResult(Layer layer, Boolean ok, Integer httpStatus, String message) {

    public static LayerResult ok(Layer layer, Integer httpStatus, String message) {
        return new LayerResult(layer, Boolean.TRUE, httpStatus, message);
    }

    public static LayerResult failed(Layer layer, Integer httpStatus, String message) {
        return new LayerResult(layer, Boolean.FALSE, httpStatus, message);
    }

    public static LayerResult skipped(Layer layer, String message) {
        return new LayerResult(layer, null, null, message);
    }
}
