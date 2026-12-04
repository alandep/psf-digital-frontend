package com.eip.modules.integration.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;

/** Consulta (somente leitura) da cotacao PTAX do Banco Central para outros modulos. */
public interface PtaxLookupApi {

    /**
     * Cotacao PTAX de venda da moeda na data (ou no ultimo dia com publicacao ate 7 dias antes).
     *
     * @return vazio quando o BCB esta indisponivel ou nao publicou cotacao; nunca um valor estimado
     */
    Optional<Cotacao> cotacaoVenda(String moeda, LocalDate dataSolicitada);

    /**
     * @param moeda          codigo de 3 letras
     * @param dataSolicitada data pedida
     * @param dataCotacao    dia da publicacao efetivamente usada
     * @param taxaVenda      BRL por unidade da moeda
     */
    record Cotacao(String moeda, LocalDate dataSolicitada, LocalDate dataCotacao, BigDecimal taxaVenda) {
    }
}
