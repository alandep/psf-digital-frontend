package com.eip.modules.bi.domain.model;

import java.math.BigDecimal;
import java.util.List;

/**
 * Dado de um Widget: o valor devolvido pela Funcao_Canonica da metrica, a variacao percentual
 * sobre o periodo anterior equivalente e, quando a metrica tem, a serie. Quando nao ha dado real,
 * {@code valor} e {@code null} e {@code semDados} traz o motivo (Sem_Dados). Dominio puro.
 *
 * @param valor              valor da metrica; {@code null} quando Sem_Dados
 * @param variacaoPercentual (atual - anterior) / anterior x 100, 2 casas; {@code null} sem valor anterior diferente de zero
 * @param serie              pontos da serie (rotulo e valor); vazia quando a metrica nao tem serie
 * @param semDados           motivo de Sem_Dados; {@code null} quando ha valor
 */
public record WidgetDado(
        BigDecimal valor,
        BigDecimal variacaoPercentual,
        List<PontoSerie> serie,
        String semDados) {

    public WidgetDado {
        serie = serie == null ? List.of() : List.copyOf(serie);
    }

    public record PontoSerie(String rotulo, BigDecimal valor) {
    }

    public static WidgetDado de(BigDecimal valor, BigDecimal variacaoPercentual, List<PontoSerie> serie) {
        return new WidgetDado(valor, variacaoPercentual, serie, null);
    }

    public static WidgetDado semDados(String motivo) {
        return new WidgetDado(null, null, List.of(), motivo);
    }

    public boolean temDados() {
        return valor != null;
    }
}
