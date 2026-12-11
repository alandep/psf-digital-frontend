package com.eip.modules.bi.application;

import com.eip.modules.bi.domain.CatalogoExplorer.Consulta;
import com.eip.modules.bi.domain.port.out.RelatorioExportacoesPort.Linha;

/** Acesso de teste as regras do Data Explorer e do Relatorio de Exportacoes. */
public final class Rodada5BiTestAccess {
    private Rodada5BiTestAccess() {
    }

    public static Consulta local(String pergunta) {
        return DataExplorerService.local(pergunta);
    }

    public static Consulta validar(Consulta c) {
        return new DataExplorerService(null, null).validar(c);
    }

    public static RelatorioExportacoesService.Item item(Linha l) {
        return RelatorioExportacoesService.item(l);
    }
}
