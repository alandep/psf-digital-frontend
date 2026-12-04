package com.eip.modules.integration.application;

import java.time.LocalDate;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.eip.modules.integration.api.PtaxLookupApi;

import lombok.RequiredArgsConstructor;

/** Implementa {@link PtaxLookupApi} delegando ao {@link PtaxService}; falha vira ausencia de cotacao. */
@Service
@RequiredArgsConstructor
public class PtaxLookupService implements PtaxLookupApi {

    private static final Logger log = LoggerFactory.getLogger(PtaxLookupService.class);

    private final PtaxService ptax;

    @Override
    public Optional<Cotacao> cotacaoVenda(String moeda, LocalDate dataSolicitada) {
        try {
            PtaxService.PtaxCotacaoView v = ptax.cotacao(moeda, dataSolicitada);
            if (v.cotacaoVenda() == null || v.cotacaoVenda().signum() <= 0) {
                return Optional.empty();
            }
            return Optional.of(new Cotacao(v.moeda(), v.dataSolicitada(), v.dataCotacao(), v.cotacaoVenda()));
        } catch (RuntimeException ex) {
            log.warn("PTAX indisponivel para {} em {}: {}", moeda, dataSolicitada, ex.getMessage());
            return Optional.empty();
        }
    }
}
