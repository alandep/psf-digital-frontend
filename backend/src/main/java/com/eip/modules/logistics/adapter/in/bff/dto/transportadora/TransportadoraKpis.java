package com.eip.modules.logistics.adapter.in.bff.dto.transportadora;

import com.eip.modules.logistics.api.Indicador;
import java.math.BigDecimal;

/**
 * KPIs of the carriers screen (docs/transportadoras-contract.md section 3).
 *
 * @param totalTransportadoras carriers matching the filters
 * @param ativas carriers with status ATIVA
 * @param transportadorasComEntregas carriers with at least one delivered shipment (the base of the means)
 * @param scoreMedio simple mean of the carriers' score that have a value, Sem_Dados when none
 * @param slaMedio simple mean (percent, 2 decimals) of the carriers' SLA that have a value
 * @param custoMedioPorTonelada simple mean (BRL, 2 decimals) of the carriers' cost per tonne that have a value
 */
public record TransportadoraKpis(
        int totalTransportadoras,
        int ativas,
        int transportadorasComEntregas,
        Indicador<Integer> scoreMedio,
        Indicador<BigDecimal> slaMedio,
        Indicador<BigDecimal> custoMedioPorTonelada) {
}
