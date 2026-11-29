package com.eip.modules.integration.domain.port.out;

import java.time.LocalDate;
import java.util.List;

import com.eip.modules.integration.domain.model.PtaxBoletim;
import com.eip.modules.integration.domain.model.PtaxMoeda;

/** API PTAX (Olinda) do Banco Central. Falhas lancam {@code IntegrationException}. */
public interface BacenPort {

    List<PtaxMoeda> moedas();

    /** Boletins no periodo (inclusive) via CotacaoMoedaPeriodo. Vazio quando nao ha publicacao. */
    List<PtaxBoletim> boletins(String moeda, LocalDate inicio, LocalDate fim);
}