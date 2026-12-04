package com.eip.modules.logistics.api;

import static org.assertj.core.api.Assertions.assertThat;

import com.eip.modules.logistics.domain.model.LogisticsContract;
import com.eip.modules.logistics.domain.model.TrackingStatus;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import org.junit.jupiter.api.Test;

/** Feature: logistica-embarques-portos-transportadoras-producao, Property 8 (delay days and tracking status). */
class MotorIndicadoresDelayPropertyTest {

    private static final LocalDate BASE = LocalDate.of(2024, 1, 1);
    private final MotorIndicadoresService motor = new MotorIndicadoresService();

    @Provide
    Arbitrary<LocalDate> datas() {
        return Arbitraries.integers().between(0, 800).map(BASE::plusDays);
    }

    @Provide
    Arbitrary<LocalDate> atasOpcionais() {
        return datas().injectNull(0.3);
    }

    // Feature: logistica-embarques-portos-transportadoras-producao, Property 8: Cálculo e consistência de dias de atraso e status de tracking
    // **Validates: Requirements 7.11**
    @Property(tries = 200)
    void delayDaysSegueFormula(
            @ForAll("datas") LocalDate etd,
            @ForAll("datas") LocalDate eta,
            @ForAll("atasOpcionais") LocalDate ata,
            @ForAll("datas") LocalDate hoje) {
        long esperado;
        if (ata != null) {
            esperado = Math.max(0, ChronoUnit.DAYS.between(eta, ata));
        } else if (eta.isBefore(hoje)) {
            esperado = ChronoUnit.DAYS.between(eta, hoje);
        } else {
            esperado = 0;
        }
        assertThat(motor.calcularDiasAtraso(eta, ata, hoje)).isEqualTo((int) esperado);
        assertThat(motor.calcularDiasAtraso(eta, ata, hoje)).isGreaterThanOrEqualTo(0);
    }

    // Feature: logistica-embarques-portos-transportadoras-producao, Property 8: Cálculo e consistência de dias de atraso e status de tracking
    // **Validates: Requirements 7.11**
    @Property(tries = 200)
    void trackingStatusSegueTresFaixas(
            @ForAll("datas") LocalDate eta,
            @ForAll("atasOpcionais") LocalDate ata,
            @ForAll("datas") LocalDate hoje,
            @ForAll int scoreRaw) {
        int score = Math.floorMod(scoreRaw, 101);
        int dias = motor.calcularDiasAtraso(eta, ata, hoje);
        TrackingStatus esperado = dias > 0
                ? TrackingStatus.DELAYED
                : score >= LogisticsContract.LIMITE_RISCO ? TrackingStatus.RISK : TrackingStatus.ON_TIME;
        assertThat(motor.derivarStatusTracking(dias, score)).isEqualTo(esperado);
    }

    @Test
    void ataAusenteEEtaNoPassadoUsaHoje() {
        LocalDate hoje = LocalDate.of(2025, 3, 10);
        assertThat(motor.calcularDiasAtraso(hoje.minusDays(4), null, hoje)).isEqualTo(4);
    }

    @Test
    void etaNoFuturoSemAtaNaoTemAtraso() {
        LocalDate hoje = LocalDate.of(2025, 3, 10);
        assertThat(motor.calcularDiasAtraso(hoje.plusDays(3), null, hoje)).isZero();
        assertThat(motor.calcularDiasAtraso(hoje, null, hoje)).isZero();
    }

    @Test
    void ataPosteriorAEtaGeraAtrasoEAtaAnteriorNaoGera() {
        LocalDate eta = LocalDate.of(2025, 3, 10);
        assertThat(motor.calcularDiasAtraso(eta, eta.plusDays(5), eta.plusDays(30))).isEqualTo(5);
        assertThat(motor.calcularDiasAtraso(eta, eta.minusDays(2), eta.plusDays(30))).isZero();
    }

    @Test
    void scoreIgualAoLimiteEhRiskEAbaixoEhOnTime() {
        assertThat(motor.derivarStatusTracking(0, LogisticsContract.LIMITE_RISCO)).isEqualTo(TrackingStatus.RISK);
        assertThat(motor.derivarStatusTracking(0, LogisticsContract.LIMITE_RISCO - 1)).isEqualTo(TrackingStatus.ON_TIME);
        assertThat(motor.derivarStatusTracking(1, 0)).isEqualTo(TrackingStatus.DELAYED);
    }
}
