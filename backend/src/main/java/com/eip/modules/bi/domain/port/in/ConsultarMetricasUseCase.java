package com.eip.modules.bi.domain.port.in;

import java.util.List;
import java.util.Map;

import com.eip.modules.bi.domain.model.Metrica;

/**
 * Inbound port: read the closed Catalogo_Metricas and validate metric codes and parameters.
 */
public interface ConsultarMetricasUseCase {

    /** Whole catalogue, in stable display order. */
    List<Metrica> listar();

    /**
     * @return the metric for the code
     * @throws com.eip.modules.bi.domain.model.MetricaInvalidaException (HTTP 422, field
     *         {@code metricCode}) when the code is not in the catalogue
     */
    Metrica porCodigo(String metricCode);

    /**
     * Validates the parameters of a Widget against the metric. Keys are the camelCase names of
     * {@code Widget.parametros}; null and blank values count as absent.
     *
     * @throws com.eip.modules.bi.domain.model.MetricaInvalidaException (HTTP 422, field = the
     *         offending parameter) when the key is not accepted by the metric or the value is
     *         outside the accepted set
     */
    Metrica validar(String metricCode, Map<String, String> parametros);
}
