package com.eip.modules.logistics.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import com.eip.modules.logistics.application.EmbarqueApplicationService.ContainerComando;
import com.eip.modules.logistics.domain.model.LogisticsException.FieldIssue;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;

/**
 * Feature: logistica-embarques-portos-transportadoras-producao, Property 5: Consistencia de pesos do container.
 *
 * <p><b>Validates: Requirements 6.6</b>
 */
class ContainerPesosValidatorPropertyTest {

    /** Valores em milesimos: tara e liquido ate 40.000,000; desvio de -30 a +30 milesimos. */
    @Property(tries = 300)
    void aceitaSeESomenteSeBrutoIgualTaraMaisLiquidoDentroDeUmCentesimo(
            @ForAll @IntRange(min = 0, max = 40_000_000) int taraMilesimos,
            @ForAll @IntRange(min = 0, max = 40_000_000) int liquidoMilesimos,
            @ForAll @IntRange(min = -30, max = 30) int desvioMilesimos) {
        BigDecimal tara = BigDecimal.valueOf(taraMilesimos, 3);
        BigDecimal liquido = BigDecimal.valueOf(liquidoMilesimos, 3);
        BigDecimal bruto = BigDecimal.valueOf((long) taraMilesimos + liquidoMilesimos + desvioMilesimos, 3);
        boolean esperado = Math.abs(desvioMilesimos) <= 10;

        assertThat(ContainerPesosValidator.pesosConsistentes(tara, liquido, bruto)).isEqualTo(esperado);

        List<FieldIssue> erros = new ArrayList<>();
        ContainerPesosValidator.validar(erros,
                List.of(new ContainerComando(null, "MSKU9070323", "40HQ", null, tara, bruto, liquido, null)));
        assertThat(erros.stream().noneMatch(e -> e.field().equals("containers[0].grossWeight"))).isEqualTo(esperado);
    }
}