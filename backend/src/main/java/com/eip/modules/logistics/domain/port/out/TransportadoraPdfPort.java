package com.eip.modules.logistics.domain.port.out;

import java.util.List;

/** Outbound port: renders the carriers list report as PDF. */
public interface TransportadoraPdfPort {

    /** One KPI of the filtered set, already formatted for display (pt-BR). */
    record Kpi(String rotulo, String valor) {
    }

    /** One report row, already formatted for display (pt-BR). */
    record Linha(
            String razaoSocial,
            String nomeFantasia,
            String cnpj,
            String modalPrincipal,
            String localizacao,
            String status,
            String score,
            String sla,
            String custoPorTonelada,
            String totalEntregas) {
    }

    byte[] relatorio(String tenant, String geradoEm, String filtros, List<Kpi> kpis, List<Linha> linhas);
}
