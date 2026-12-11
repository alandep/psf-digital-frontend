package com.eip.modules.finance.application;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.eip.modules.finance.api.FinanceIndicadoresPort;
import com.eip.modules.finance.domain.port.in.GerenciarPagamentosUseCase;
import com.eip.modules.finance.domain.port.in.GerenciarPagamentosUseCase.ResumoFinanceiro;

import lombok.RequiredArgsConstructor;

/**
 * Implements {@link FinanceIndicadoresPort} by delegating to
 * {@link GerenciarPagamentosUseCase#resumo(String)}, so no calculation is duplicated.
 */
@Service
@RequiredArgsConstructor
public class FinanceIndicadoresService implements FinanceIndicadoresPort {

    private final GerenciarPagamentosUseCase pagamentos;

    @Override
    @Transactional(readOnly = true)
    public ResumoFinanceiroIndicador resumo() {
        ResumoFinanceiro r = pagamentos.resumo(null);
        return new ResumoFinanceiroIndicador(r.totalReceber(), r.totalPagar(), r.saldo());
    }
}
