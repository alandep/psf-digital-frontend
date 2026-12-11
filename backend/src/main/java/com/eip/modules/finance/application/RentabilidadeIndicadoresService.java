package com.eip.modules.finance.application;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.function.Function;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.eip.modules.finance.api.RentabilidadeIndicadoresPort;
import com.eip.modules.finance.domain.model.RentabilidadeAnalise;
import com.eip.modules.finance.domain.port.in.GerenciarRentabilidadeUseCase;

import lombok.RequiredArgsConstructor;

/**
 * Implements {@link RentabilidadeIndicadoresPort} over {@link GerenciarRentabilidadeUseCase#listar()}
 * (the list the profitability screen shows), averaging the denormalised headline columns.
 */
@Service
@RequiredArgsConstructor
public class RentabilidadeIndicadoresService implements RentabilidadeIndicadoresPort {

    private static final int SCALE = 2;

    private final GerenciarRentabilidadeUseCase rentabilidade;

    @Override
    @Transactional(readOnly = true)
    public ResumoRentabilidade resumo(LocalDate inicio, LocalDate fim) {
        List<RentabilidadeAnalise> doPeriodo = rentabilidade.listar().stream()
                .filter(a -> noPeriodo(a, inicio, fim))
                .toList();
        return new ResumoRentabilidade(
                doPeriodo.size(),
                media(doPeriodo, a -> a.score() == null ? null : BigDecimal.valueOf(a.score())),
                media(doPeriodo, RentabilidadeAnalise::margem));
    }

    private static boolean noPeriodo(RentabilidadeAnalise a, LocalDate inicio, LocalDate fim) {
        if (inicio == null && fim == null) {
            return true;
        }
        if (a.createdAt() == null) {
            return false;
        }
        LocalDate dia = a.createdAt().withOffsetSameInstant(ZoneOffset.UTC).toLocalDate();
        return (inicio == null || !dia.isBefore(inicio)) && (fim == null || !dia.isAfter(fim));
    }

    private static BigDecimal media(List<RentabilidadeAnalise> itens,
            Function<RentabilidadeAnalise, BigDecimal> campo) {
        BigDecimal soma = BigDecimal.ZERO;
        long n = 0;
        for (RentabilidadeAnalise a : itens) {
            BigDecimal v = campo.apply(a);
            if (v != null) {
                soma = soma.add(v);
                n++;
            }
        }
        return n == 0 ? null : soma.divide(BigDecimal.valueOf(n), SCALE, RoundingMode.HALF_UP);
    }
}
