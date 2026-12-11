package com.eip.modules.integration.api;

import java.util.List;
import java.util.Optional;

/**
 * Consulta (somente leitura) da Nomenclatura Comum do Mercosul vigente, publicada pelo Portal Unico Siscomex
 * (classif/api/publico/nomenclatura). Sem credenciais; o resultado fica em cache e nunca e inventado.
 */
public interface NcmLookupApi {

    /**
     * @param codigo         NCM com 8 digitos, formatado {@code 0000.00.00}
     * @param descricao      descricao do item
     * @param descricaoCompleta capitulo > posicao > subposicao > item, para exibicao
     */
    record Ncm(String codigo, String descricao, String descricaoCompleta) {
    }

    /** Item NCM vigente (8 digitos); vazio quando nao existe ou a base esta indisponivel. */
    Optional<Ncm> consultar(String codigo);

    /** Busca por codigo (prefixo) ou palavras da descricao, so itens de 8 digitos. */
    List<Ncm> buscar(String termo, int limite);

    /** Ato legal e data de vigencia da base carregada; vazio se indisponivel. */
    Optional<String> vigencia();
}
