package com.eip.modules.reference.api;

import java.util.List;

/**
 * Leitura (somente consulta) dos catalogos comerciais de referencia para outros modulos (construtor de telas):
 * portos, incoterms, moedas e unidades, os mesmos de {@code /bff/referencias}.
 */
public interface ReferenciasComerciaisPort {

    /** Item de catalogo: codigo gravado, descricao exibida e complemento (pais do porto, por exemplo). */
    record Item(String codigo, String descricao, String complemento) {
    }

    List<Item> portos();

    List<Item> incoterms();

    List<Item> moedas();

    List<Item> unidades();
}
