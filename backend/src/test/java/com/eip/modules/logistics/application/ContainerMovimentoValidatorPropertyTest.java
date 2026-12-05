package com.eip.modules.logistics.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import com.eip.modules.logistics.domain.model.ContainerStatus;

import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import net.jqwik.api.constraints.IntRange;

/**
 * Feature: logistica-compliance-navios-containers-licencas-producao, Property 9: Consistencia de pesos e de datas de
 * movimentacao do container (tarefa 5.6).
 *
 * <p><b>Validates: Requirements 6.6, 7.9</b>
 */
class ContainerMovimentoValidatorPropertyTest {

    private static final LocalDate BASE = LocalDate.of(2025, 1, 1);

    @Provide
    Arbitrary<LocalDate> datasOpcionais() {
        return Arbitraries.integers().between(0, 60).map(BASE::plusDays).injectNull(0.35);
    }

    /** A ordem e valida se e somente se as datas informadas, na ordem da cadeia, nao decrescem. */
    @Property(tries = 400)
    void ordemValidaSeESomenteSeAsDatasInformadasNaoDecrescem(@ForAll("datasOpcionais") LocalDate gateIn,
            @ForAll("datasOpcionais") LocalDate embarque, @ForAll("datasOpcionais") LocalDate descarga,
            @ForAll("datasOpcionais") LocalDate gateOut, @ForAll("datasOpcionais") LocalDate devolucao) {
        List<LocalDate> informadas = new ArrayList<>();
        for (LocalDate d : new LocalDate[] {gateIn, embarque, descarga, gateOut, devolucao}) {
            if (d != null) {
                informadas.add(d);
            }
        }
        List<LocalDate> ordenadas = new ArrayList<>(informadas);
        Collections.sort(ordenadas);
        boolean esperado = informadas.equals(ordenadas);

        assertThat(ContainerMovimentoValidator.ordemValida(gateIn, embarque, descarga, gateOut, devolucao))
                .isEqualTo(esperado);
        int fora = ContainerMovimentoValidator.primeiraForaDeOrdem(gateIn, embarque, descarga, gateOut, devolucao);
        assertThat(fora < 0).isEqualTo(esperado);
    }

    /** Cada status exige exatamente a data correspondente; os demais nao exigem nenhuma. */
    @Property(tries = 50)
    void statusExigeADataCorrespondente(@ForAll ContainerStatus status) {
        boolean exige = status != ContainerStatus.RESERVADO && status != ContainerStatus.EM_TRANSITO
                && status != ContainerStatus.RETIDO;
        assertThat(ContainerMovimentoValidator.exigirData(status, null).isEmpty()).isEqualTo(!exige);
        assertThat(ContainerMovimentoValidator.exigirData(status, BASE)).isEmpty();
    }

    /** Pesos: bruto < tara e invalido; com tara e liquido, so e valido se bruto = tara + liquido (+-0,01). */
    @Property(tries = 400)
    void pesosValidosSeESomenteSeBrutoNaoMenorQueTaraEIgualASomaQuandoHaLiquido(
            @ForAll @IntRange(min = 0, max = 40_000_000) int taraMilesimos,
            @ForAll @IntRange(min = 0, max = 40_000_000) int liquidoMilesimos,
            @ForAll @IntRange(min = -30, max = 30) int desvioMilesimos) {
        BigDecimal tara = BigDecimal.valueOf(taraMilesimos, 3);
        BigDecimal liquido = BigDecimal.valueOf(liquidoMilesimos, 3);
        BigDecimal bruto = tara.add(liquido).add(BigDecimal.valueOf(desvioMilesimos, 3));
        boolean esperado = bruto.signum() >= 0 && bruto.compareTo(tara) >= 0 && Math.abs(desvioMilesimos) <= 10;

        assertThat(ContainerMovimentoValidator.pesosValidos(tara, liquido, bruto)).isEqualTo(esperado);
        // Sem liquido conhecido, so o limite inferior (a tara) vale.
        assertThat(ContainerMovimentoValidator.pesosValidos(tara, null, bruto))
                .isEqualTo(bruto.signum() >= 0 && bruto.compareTo(tara) >= 0);
        // Sem peso bruto nada a validar.
        assertThat(ContainerMovimentoValidator.pesosValidos(tara, liquido, null)).isTrue();
    }
}
