package com.eip.modules.logistics.domain.port.out;

import java.util.List;

/** Outbound port: renders the ports list report as PDF. */
public interface PortoPdfPort {

    /** One KPI of the filtered set, already formatted for display (pt-BR). */
    record Kpi(String rotulo, String valor) {
    }

    /** One report row, already formatted for display (pt-BR). */
    record Linha(
            String nome,
            String unLocode,
            String pais,
            String cidade,
            String tipo,
            String operador,
            String capacidadeAnual,
            String status,
            String score,
            String congestionamento) {
    }

    byte[] relatorio(String tenant, String geradoEm, String filtros, List<Kpi> kpis, List<Linha> linhas);
}
