package com.eip.modules.bi.domain.model;

import com.eip.platform.error.BusinessRuleException;

/**
 * Metrica ou parametro de metrica fora do Catalogo_Metricas. Mapeia para HTTP 422 e indica o
 * campo ofensor ({@code metricCode} ou o nome do parametro).
 */
public class MetricaInvalidaException extends BusinessRuleException {

    public static final String CODE_METRICA = "METRIC_CODE_INVALID";
    public static final String CODE_PARAMETRO = "METRIC_PARAM_INVALID";

    private final String campo;

    public MetricaInvalidaException(String code, String campo, String mensagem) {
        super(code, campo + ": " + mensagem);
        this.campo = campo;
    }

    public String campo() {
        return campo;
    }

    public static MetricaInvalidaException metricaDesconhecida(String codigo) {
        return new MetricaInvalidaException(CODE_METRICA, "metricCode",
                "metrica fora do catalogo: " + (codigo == null ? "(vazio)" : codigo));
    }

    public static MetricaInvalidaException parametro(String chave, String mensagem) {
        return new MetricaInvalidaException(CODE_PARAMETRO, chave, mensagem);
    }
}
