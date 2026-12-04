package com.eip.modules.logistics.api;

import static org.assertj.core.api.Assertions.assertThat;

import com.eip.modules.logistics.domain.model.LogisticsContract.CongestionLevel;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;

/** Feature: logistica-embarques-portos-transportadoras-producao, Properties 10 and 16. */
class MotorIndicadoresCongestionDeterminismPropertyTest {

    private static final LocalDate BASE = LocalDate.of(2024, 1, 1);
    private final MotorIndicadoresService motor = new MotorIndicadoresService();

    private static CongestionLevel esperado(int ativos, int capacidade) {
        // exact integer arithmetic: ativos/capacidade >= 0.9 <=> 10*ativos >= 9*capacidade, etc.
        long a = ativos;
        long c = capacidade;
        if (a * 10 >= c * 9) {
            return CongestionLevel.CRITICAL;
        }
        if (a * 4 >= c * 3) {
            return CongestionLevel.HIGH;
        }
        if (a * 2 >= c) {
            return CongestionLevel.MEDIUM;
        }
        return CongestionLevel.LOW;
    }

    // Feature: logistica-embarques-portos-transportadoras-producao, Property 10: Classificação de congestionamento por faixas
    // **Validates: Requirements 7.11**
    @Property(tries = 300)
    void congestionamentoSegueFaixas(
            @ForAll("ativosQuaisquer") int ativos, @ForAll("capacidades") int capacidade) {
        Indicador<CongestionLevel> r = motor.derivarCongestionamento(ativos, capacidade);
        assertThat(r.semDados()).isFalse();
        assertThat(r.valor()).isEqualTo(esperado(ativos, capacidade));
    }

    // Feature: logistica-embarques-portos-transportadoras-producao, Property 10: valores exatamente nos limites 0.5, 0.75 e 0.9
    // **Validates: Requirements 7.11**
    @Property(tries = 200)
    void congestionamentoNosLimitesExatos(@ForAll("multiplos") int k) {
        // capacity = 20k gives exact occupancy limits: 10k -> 0.5, 15k -> 0.75, 18k -> 0.9
        int cap = 20 * k;
        assertThat(motor.derivarCongestionamento(10 * k, cap).valor()).isEqualTo(CongestionLevel.MEDIUM);
        assertThat(motor.derivarCongestionamento(10 * k - 1, cap).valor()).isEqualTo(CongestionLevel.LOW);
        assertThat(motor.derivarCongestionamento(15 * k, cap).valor()).isEqualTo(CongestionLevel.HIGH);
        assertThat(motor.derivarCongestionamento(15 * k - 1, cap).valor()).isEqualTo(CongestionLevel.MEDIUM);
        assertThat(motor.derivarCongestionamento(18 * k, cap).valor()).isEqualTo(CongestionLevel.CRITICAL);
        assertThat(motor.derivarCongestionamento(18 * k - 1, cap).valor()).isEqualTo(CongestionLevel.HIGH);
    }

    @Provide
    Arbitrary<Integer> ativosQuaisquer() {
        return Arbitraries.integers().between(0, 5000);
    }

    @Provide
    Arbitrary<Integer> capacidades() {
        return Arbitraries.integers().between(1, 2000);
    }

    @Provide
    Arbitrary<Integer> multiplos() {
        return Arbitraries.integers().between(1, 1000);
    }

    @Provide
    Arbitrary<LocalDate> datasOpcionais() {
        return Arbitraries.integers().between(0, 800).map(BASE::plusDays).injectNull(0.2);
    }

    @Provide
    Arbitrary<Double> taxasOpcionais() {
        return Arbitraries.doubles().between(-0.5, 1.5).injectNull(0.3);
    }

    @Provide
    Arbitrary<BigDecimal> decimais() {
        return Arbitraries.bigDecimals().between(BigDecimal.ZERO, new BigDecimal("100000")).ofScale(2)
                .injectNull(0.2);
    }

    @Provide
    Arbitrary<List<MotorIndicadoresService.CandidatoTransportadora>> candidatos() {
        Arbitrary<MotorIndicadoresService.CandidatoTransportadora> c = Arbitraries.integers().between(0, 30)
                .flatMap(entregas -> Arbitraries.integers().between(0, 40).flatMap(prazo ->
                        Arbitraries.integers().between(0, 6).flatMap(id ->
                                decimais().map(custo -> new MotorIndicadoresService.CandidatoTransportadora(
                                        "T" + id, "Transp " + id, id != 6, entregas, prazo, custo,
                                        id % 2 == 0 ? Boolean.TRUE : null)))));
        return c.list().ofMaxSize(15);
    }

    @Provide
    Arbitrary<List<MotorIndicadoresService.HistoricoRota>> historicos() {
        Arbitrary<MotorIndicadoresService.HistoricoRota> h = Arbitraries.integers().between(0, 3).flatMap(p ->
                Arbitraries.integers().between(0, 3).flatMap(r ->
                        decimais().flatMap(custo ->
                                Arbitraries.integers().between(0, 40).injectNull(0.2).flatMap(tempo ->
                                        Arbitraries.integers().between(0, 20).map(atraso ->
                                                new MotorIndicadoresService.HistoricoRota(
                                                        "P" + p, "Porto " + p, "R" + r, custo, tempo, atraso))))));
        return h.list().ofMaxSize(30);
    }

    @Provide
    Arbitrary<List<MotorIndicadoresService.Entrega>> entregas() {
        Arbitrary<MotorIndicadoresService.Entrega> e = datasOpcionais().flatMap(eta ->
                datasOpcionais().map(ata -> new MotorIndicadoresService.Entrega(eta, ata)));
        return e.list().ofMaxSize(20);
    }

    // Feature: logistica-embarques-portos-transportadoras-producao, Property 16: Determinismo do Motor_Indicadores (score, alerta, risco, congestionamento)
    // **Validates: Requirements 7.11**
    @Property(tries = 200)
    void determinismoScoreAlertaCongestionamento(
            @ForAll("ativosQuaisquer") int ativos,
            @ForAll("capacidades") int capacidade,
            @ForAll("datasOpcionais") LocalDate eta,
            @ForAll("datasOpcionais") LocalDate ata,
            @ForAll("datasOpcionais") LocalDate hoje,
            @ForAll @net.jqwik.api.constraints.IntRange(min = 0, max = 10) int docsObrig,
            @ForAll @net.jqwik.api.constraints.IntRange(min = 0, max = 12) int docsPres,
            @ForAll("taxasOpcionais") Double taxaT,
            @ForAll("taxasOpcionais") Double taxaP,
            @ForAll("taxasOpcionais") Double espera,
            @ForAll("decimais") BigDecimal custo,
            @ForAll("decimais") BigDecimal ref) {
        MotorIndicadoresService a = new MotorIndicadoresService();
        MotorIndicadoresService b = new MotorIndicadoresService();

        int atraso1 = a.calcularDiasAtraso(eta, ata, hoje);
        assertThat(b.calcularDiasAtraso(eta, ata, hoje)).isEqualTo(atraso1);

        int score1 = a.calcularScoreRiscoEmbarque(atraso1, eta, hoje, docsObrig, docsPres, taxaT, taxaP);
        int score2 = b.calcularScoreRiscoEmbarque(atraso1, eta, hoje, docsObrig, docsPres, taxaT, taxaP);
        assertThat(score2).isEqualTo(score1);
        assertThat(b.derivarStatusTracking(atraso1, score1)).isEqualTo(a.derivarStatusTracking(atraso1, score1));

        assertThat(b.derivarCongestionamento(ativos, capacidade)).isEqualTo(a.derivarCongestionamento(ativos, capacidade));
        assertThat(b.calcularOcupacao(ativos, capacidade)).isEqualTo(a.calcularOcupacao(ativos, capacidade));

        assertThat(b.calcularScoreLogisticoPorto(ativos, espera, taxaT, taxaP, 0.5))
                .isEqualTo(a.calcularScoreLogisticoPorto(ativos, espera, taxaT, taxaP, 0.5));
        assertThat(b.calcularScoreTransportadora(docsObrig, custo, custo, ref))
                .isEqualTo(a.calcularScoreTransportadora(docsObrig, custo, custo, ref));
    }

    // Feature: logistica-embarques-portos-transportadoras-producao, Property 16: Determinismo do Motor_Indicadores (KPIs e ranking)
    // **Validates: Requirements 7.11**
    @Property(tries = 150)
    void determinismoKpisERanking(
            @ForAll("entregas") List<MotorIndicadoresService.Entrega> entregas,
            @ForAll("candidatos") List<MotorIndicadoresService.CandidatoTransportadora> candidatos,
            @ForAll("historicos") List<MotorIndicadoresService.HistoricoRota> historico) {
        MotorIndicadoresService a = new MotorIndicadoresService();
        MotorIndicadoresService b = new MotorIndicadoresService();

        assertThat(b.calcularSla(new ArrayList<>(entregas))).isEqualTo(a.calcularSla(entregas));
        assertThat(b.montarRankingTransportadoras(new ArrayList<>(candidatos)))
                .isEqualTo(a.montarRankingTransportadoras(candidatos));
        assertThat(b.montarAlternativasRota(new ArrayList<>(historico)))
                .isEqualTo(a.montarAlternativasRota(historico));

        List<MotorIndicadoresService.CargaFrete> cargas = new ArrayList<>();
        for (MotorIndicadoresService.HistoricoRota h : historico) {
            cargas.add(new MotorIndicadoresService.CargaFrete(h.custo(),
                    h.tempoDias() == null ? null : BigDecimal.valueOf(h.tempoDias())));
        }
        assertThat(b.calcularCustoPorTonelada(cargas)).isEqualTo(a.calcularCustoPorTonelada(cargas));
    }
}
