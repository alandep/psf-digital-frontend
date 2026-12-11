package com.eip.modules.supplychain.application;

import java.time.LocalDate;

import com.eip.modules.supplychain.domain.FornecedorPort.Indicadores;

/** Acesso de teste ao score de {@link FornecedorService}. */
public final class FornecedorTestAccess {
    private FornecedorTestAccess() {
    }

    public static int score(String status, Indicadores ind, LocalDate hoje) {
        return FornecedorService.score(status, ind, hoje);
    }
}
