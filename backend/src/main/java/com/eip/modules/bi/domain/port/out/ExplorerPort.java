package com.eip.modules.bi.domain.port.out;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import com.eip.modules.bi.domain.CatalogoExplorer.Consulta;

/** Executa consultas validadas do Data Explorer e lista valores distintos de uma dimensao (para o filtro). */
public interface ExplorerPort {

    record Linha(String rotulo, BigDecimal valor) {
    }

    List<Linha> executar(UUID org, Consulta c);

    List<String> valores(UUID org, String dataset, String dimensao);
}
