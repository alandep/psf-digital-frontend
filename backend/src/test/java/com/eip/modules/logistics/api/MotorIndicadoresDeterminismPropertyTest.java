package com.eip.modules.logistics.api;

import static org.assertj.core.api.Assertions.assertThat;

import com.eip.modules.logistics.api.MotorIndicadoresService.MovimentoContainer;
import com.eip.modules.logistics.api.MotorIndicadoresService.ViagemNavio;
import com.eip.modules.logistics.domain.model.ShipmentStatus;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.Combinators;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;

/** Feature: logistica-compliance-navios-containers-licencas-producao, Property 11 (Motor_Indicadores side). */
class MotorIndicadoresDeterminismPropertyTest {

    private static final LocalDate BASE = LocalDate.of(2024, 1, 1);
    private final MotorIndicadoresService motor = new MotorIndicadoresService();

    @Provide
    Arbitrary<LocalDate> datas() {
        return Arbitraries.integers().between(0, 200).map(BASE::plusDays);
    }

    private Arbitrary<LocalDate> opcionais() {
        return datas().injectNull(0.25);
    }

    @Provide
    Arbitrary<List<ViagemNavio>> viagens() {
        return Combinators.combine(Arbitraries.integers().between(1, 9), Arbitraries.of(ShipmentStatus.class),
                opcionais(), opcionais(), opcionais(), Arbitraries.of("Santos", "Rotterdam", null))
                .as((i, st, etd, eta, ata, porto) -> new ViagemNavio("E" + i, "SH-" + i, st, etd, eta, ata,
                        porto, i % 2 == 0 ? "Valencia" : null, "Shanghai"))
                .list().ofMaxSize(5);
    }

    @Provide
    Arbitrary<MovimentoContainer> containers() {
        Arbitrary<BigDecimal> taxa = Arbitraries.integers().between(0, 500).map(BigDecimal::valueOf).injectNull(0.2);
        return Combinators.combine(
                Arbitraries.of("RESERVADO", "GATE_IN", "CARREGADO", "EM_TRANSITO", "CHEGOU", "GATE_OUT",
                        "DEVOLVIDO", "RETIDO"),
                opcionais(), opcionais(), opcionais(), opcionais(),
                Arbitraries.integers().between(0, 15).injectNull(0.2),
                Arbitraries.integers().between(0, 15).injectNull(0.2), taxa)
                .as((st, gi, de, go, dv, fd, fdd, tx) -> new MovimentoContainer(st, gi, de, go, dv, fd, fdd, tx, tx));
    }

    // Feature: logistica-compliance-navios-containers-licencas-producao, Property 11: Determinismo dos motores de cálculo
    // **Validates: Requirements 7.15, 26.2**
    @Property(tries = 200)
    void mesmaEntradaEMesmaDataGeramMesmaSaidaEmCadaFuncao(
            @ForAll("viagens") List<ViagemNavio> viagens,
            @ForAll("containers") MovimentoContainer mov,
            @ForAll("datas") LocalDate hoje,
            @ForAll("datas") LocalDate eta,
            @ForAll("datas") LocalDate etaAta) {
        var atual = motor.selecionarViagemAtual(viagens).orElse(null);

        Map<String, Supplier<Object>> funcoes = new LinkedHashMap<>();
        funcoes.put("calcularDiasAtraso", () -> motor.calcularDiasAtraso(eta, etaAta, hoje));
        funcoes.put("calcularScoreRiscoEmbarque",
                () -> motor.calcularScoreRiscoEmbarque(3, eta, hoje, 4, 2, 0.3, null));
        funcoes.put("selecionarViagemAtual", () -> motor.selecionarViagemAtual(viagens));
        funcoes.put("derivarStatusNavio", () -> motor.derivarStatusNavio(atual));
        funcoes.put("calcularKpisNavios", () -> motor.calcularKpisNavios(viagens, hoje));
        funcoes.put("montarEscalas", () -> motor.montarEscalas(viagens));
        funcoes.put("localizarNavio", () -> motor.localizarNavio(motor.montarEscalas(viagens)));
        funcoes.put("calcularDiasDemurrage",
                () -> motor.calcularDiasDemurrage(mov.descarga(), mov.gateOut(), mov.freeDays(), hoje));
        funcoes.put("calcularCustos", () -> motor.calcularCustos(mov, hoje));
        funcoes.put("calcularProjecao", () -> motor.calcularProjecao(mov, hoje));
        funcoes.put("classificarRiscoDemurrage", () -> motor.classificarRiscoDemurrage(mov, hoje));
        funcoes.put("calcularKpisContainers", () -> motor.calcularKpisContainers(List.of(mov), hoje));
        funcoes.put("contarChipsStatus", () -> motor.contarChipsStatus(List.of(mov.status())));
        funcoes.put("derivarLocalizacaoContainer",
                () -> motor.derivarLocalizacaoContainer(mov.status(), "Santos", "Shanghai", "Valencia"));

        funcoes.forEach((nome, f) -> assertThat(f.get()).as(nome).isEqualTo(f.get()));
    }
}
