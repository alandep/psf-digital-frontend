package com.eip.modules.compliance.domain.port.out;

import java.util.List;

/** Outbound port: relatorio tabular em PDF, com valores ja formatados para exibicao. */
public interface RelatorioTabelaPdfPort {

    record Secao(String titulo, List<String> cabecalho, List<List<String>> linhas) {
    }

    /** @param indicadores linhas "Rotulo: valor" */
    record Relatorio(String titulo, String tenant, String geradoEm, String filtros, List<String> indicadores,
            List<Secao> secoes) {
    }

    byte[] renderizar(Relatorio relatorio);
}
