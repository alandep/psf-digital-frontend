package com.eip.modules.compliance.domain.port.out;

import java.util.List;

/** Outbound port: renderiza o relatorio de licencas em PDF (pt-BR). */
public interface LicencaPdfPort {

    /** Linha da lista de licencas, ja formatada para exibicao. */
    record Linha(String numero, String numeroOficial, String tipo, String empresa, String produto, String orgao,
            String pais, String status, String validade, String score, String risco) {
    }

    /** Linha do painel de restricoes, ja formatada. */
    record RestricaoLinha(String severidade, String tipo, String pais, String produto, String descricao,
            String inicio, String fim) {
    }

    /**
     * @param kpis linhas "Rotulo: valor" dos KPIs do conjunto filtrado
     */
    byte[] relatorio(String tenant, String geradoEm, String filtros, List<String> kpis,
            List<RestricaoLinha> restricoes, int total, List<Linha> linhas);
}
