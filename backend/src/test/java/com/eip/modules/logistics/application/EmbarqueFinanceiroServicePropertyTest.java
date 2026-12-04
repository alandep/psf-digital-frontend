package com.eip.modules.logistics.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.LongRange;

/**
 * Feature: logistica-embarques-portos-transportadoras-producao, Property 9: Soma do custo logistico total.
 *
 * <p><b>Validates: Requirements 10.3</b>
 */
class EmbarqueFinanceiroServicePropertyTest {

    @Property(tries = 200)
    void totalCostEhASomaExataDosTresValores(
            @ForAll @LongRange(min = 0, max = 100_000_000_000L) long freteCentavos,
            @ForAll @LongRange(min = 0, max = 100_000_000_000L) long seguroCentavos,
            @ForAll @LongRange(min = 0, max = 100_000_000_000L) long taxasCentavos) {
        BigDecimal frete = BigDecimal.valueOf(freteCentavos, 2);
        BigDecimal seguro = BigDecimal.valueOf(seguroCentavos, 2);
        BigDecimal taxas = BigDecimal.valueOf(taxasCentavos, 2);
        BigDecimal esperado = BigDecimal.valueOf(freteCentavos + seguroCentavos + taxasCentavos, 2);

        assertThat(EmbarqueFinanceiroService.totalCost(frete, seguro, taxas)).isEqualByComparingTo(esperado);
    }
}