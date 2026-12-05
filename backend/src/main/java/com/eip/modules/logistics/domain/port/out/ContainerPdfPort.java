package com.eip.modules.logistics.domain.port.out;

import java.util.List;

/** Outbound port: renderiza o relatorio da lista de containers em PDF. */
public interface ContainerPdfPort {

    /** Linha do relatorio, ja formatada para exibicao (pt-BR). */
    record Linha(
            String numero,
            String tamanho,
            String tipo,
            String status,
            String localizacao,
            String navio,
            String booking,
            String freeDaysRestantes,
            String risco,
            String custoAcumulado) {
    }

    /**
     * @param kpis linhas "Rotulo: valor" dos KPIs do conjunto filtrado
     */
    byte[] relatorio(String tenant, String geradoEm, String filtros, List<String> kpis, int total, List<Linha> linhas);
}
