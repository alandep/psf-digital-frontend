package com.eip.modules.bi.domain.model;

import java.util.List;

/**
 * Entrada imutavel do Catalogo_Metricas. Dominio puro.
 *
 * @param codigo           codigo unico e estavel da metrica (entrada {@code metricCode} do Widget)
 * @param grupo            grupo de exibicao
 * @param rotulo           nome legivel
 * @param unidade          unidade do valor: QTD, MOEDA, PERCENTUAL, DIAS, PONTOS, MOEDA_POR_TONELADA ou TAXA_CAMBIO
 * @param tiposCompativeis tipos de Widget que podem exibir a metrica
 * @param parametros       parametros aceitos
 * @param fonte            Funcao_Canonica de origem
 * @param semFonteReal     {@code true} somente quando nao existe fonte real (a metrica nao deveria constar do catalogo)
 */
public record Metrica(
        String codigo,
        GrupoMetrica grupo,
        String rotulo,
        String unidade,
        List<TipoWidgetBi> tiposCompativeis,
        List<ParametroMetrica> parametros,
        FonteMetrica fonte,
        boolean semFonteReal) {

    public Metrica {
        tiposCompativeis = List.copyOf(tiposCompativeis);
        parametros = List.copyOf(parametros);
    }

    public boolean aceita(ParametroMetrica parametro) {
        return parametros.contains(parametro);
    }

    public boolean compativelCom(TipoWidgetBi tipo) {
        return tiposCompativeis.contains(tipo);
    }
}
