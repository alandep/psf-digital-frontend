package com.eip.modules.logistics.domain.port.out;

import java.util.List;

/** Outbound port: renders the vessel list report as PDF. */
public interface NavioPdfPort {

    /** One report row, already formatted for display (pt-BR). */
    record Linha(
            String nome,
            String imo,
            String bandeira,
            String tipo,
            String capacidade,
            String operador,
            String localizacao,
            String eta,
            String status,
            String diasAtraso) {
    }

    byte[] relatorio(String tenant, String geradoEm, String filtros, int total, List<Linha> linhas);
}
