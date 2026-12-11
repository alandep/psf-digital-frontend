package com.eip.modules.finance.api;

import java.math.BigDecimal;

/**
 * Public port of the finance module exposing the financial summary of the current tenant
 * (open receivables and open payables). Backed by the same calculation used by the
 * payments screen, so every consumer sees identical numbers.
 */
public interface FinanceIndicadoresPort {

    /**
     * Summarises the open entries (pending or overdue) of the current tenant. The tenant is
     * resolved from the request-scoped context and enforced by Row-Level Security.
     *
     * @return totals of open receivables and payables; zero (never {@code null}) when there are none
     */
    ResumoFinanceiroIndicador resumo();

    /**
     * Financial summary of open entries.
     *
     * @param contasAReceber     sum of open receivables (RECEBIMENTO, pending or overdue)
     * @param pagamentosPendentes sum of open payables (PAGAMENTO, pending or overdue)
     * @param saldo              {@code contasAReceber - pagamentosPendentes}
     */
    record ResumoFinanceiroIndicador(
            BigDecimal contasAReceber,
            BigDecimal pagamentosPendentes,
            BigDecimal saldo) {
    }
}
