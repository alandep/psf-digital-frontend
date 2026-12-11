package com.eip.modules.bi.domain.port.in;

import java.util.Map;

import com.eip.modules.bi.domain.model.WidgetDado;

/**
 * Inbound port: resolves a metric code and its parameters to the data of a Widget, always through
 * the metric's Funcao_Canonica (no dynamic SQL, no client expression).
 */
public interface ConsultarDadosWidgetUseCase {

    /**
     * @param metricCode code of the Catalogo_Metricas
     * @param parametros camelCase keys of {@code Widget.parametros}; null and blank values count as absent
     * @return the data; {@link WidgetDado#semDados()} filled when the source has no real data
     * @throws com.eip.modules.bi.domain.model.MetricaInvalidaException (HTTP 422) for a code or
     *         parameter outside the catalogue
     */
    WidgetDado dados(String metricCode, Map<String, String> parametros);
}
