package com.eip.modules.logistics.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;

import com.eip.modules.logistics.api.MotorIndicadoresService.KpisContainers;
import com.eip.modules.logistics.api.MotorIndicadoresService.MovimentoContainer;
import com.eip.modules.logistics.domain.model.ContainerStatus;

import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.Combinators;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;

/**
 * Feature: logistica-compliance-navios-containers-licencas-producao, tarefa 5.4: Property 6 (KPIs de containers
 * consistentes com o conjunto), Property 7 (localizacao e funcao total do status) e Property 13 (parte: metamorfica
 * do custo de demurrage).
 *
 * <p><b>Validates: Requirements 5.1, 7.11, 7.12, 5.7, 7.16</b>
 */
class MotorIndicadoresContainersPropertyTest {

    private static final LocalDate BASE = LocalDate.of(2025, 1, 1);
    private static final List<String> STATUS = java.util.Arrays.stream(ContainerStatus.values()).map(Enum::name).toList();

    private final MotorIndicadoresService motor = new MotorIndicadoresService();

    @Provide
    Arbitrary<LocalDate> datas() {
        return Arbitraries.integers().between(0, 120).map(BASE::plusDays);
    }

    @Provide
    Arbitrary<MovimentoContainer> movimentos() {
        Arbitrary<LocalDate> opcional = datas().injectNull(0.3);
        Arbitrary<BigDecimal> taxa = Arbitraries.integers().between(0, 50_000).map(v -> BigDecimal.valueOf(v, 2));
        return Combinators.combine(Arbitraries.of(STATUS), opcional, opcional, opcional, opcional,
                Arbitraries.integers().between(0, 20), Arbitraries.integers().between(0, 20), taxa)
                .as((st, gi, de, go, dv, fd, fdd, tx) -> new MovimentoContainer(st, gi, de, go, dv, fd, fdd,
                        tx, tx.add(BigDecimal.ONE)));
    }

    @Provide
    Arbitrary<List<MovimentoContainer>> conjuntos() {
        return movimentos().list().ofMaxSize(12);
    }

    // Property 6
    @Property(tries = 300)
    void kpisConferemComAContagemEAsSomasDoConjunto(@ForAll("conjuntos") List<MovimentoContainer> conjunto,
            @ForAll("datas") LocalDate hoje) {
        KpisContainers k = motor.calcularKpisContainers(conjunto, hoje);
        List<MovimentoContainer> ativos = conjunto.stream().filter(m -> !"DEVOLVIDO".equals(m.status())).toList();

        assertThat(k.totalAtivos()).isEqualTo(ativos.size());
        assertThat(k.riscoDemurrage()).isEqualTo(ativos.stream().filter(m -> motor.classificarRiscoDemurrage(m, hoje))
                .count());
        BigDecimal custo = ativos.stream().map(m -> motor.calcularCustos(m, hoje).custoAcumulado())
                .reduce(BigDecimal.ZERO, BigDecimal::add).setScale(2, RoundingMode.HALF_UP);
        assertThat(k.custoDemurrageTotal()).isEqualByComparingTo(custo);
        assertThat(k.riscoDemurrage()).isLessThanOrEqualTo(k.totalAtivos());

        List<MovimentoContainer> comGateIn = ativos.stream().filter(m -> m.gateIn() != null).toList();
        if (comGateIn.isEmpty()) {
            assertThat(k.dwellTimeMedio().semDados()).isTrue();
            assertThat(k.dwellTimeMedio().valor()).isNull();
        } else {
            BigDecimal soma = comGateIn.stream().map(m -> BigDecimal.valueOf(ChronoUnit.DAYS.between(m.gateIn(),
                    m.gateOut() != null ? m.gateOut() : hoje))).reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal media = soma.divide(BigDecimal.valueOf(comGateIn.size()), 1, RoundingMode.HALF_UP);
            assertThat(k.dwellTimeMedio().semDados()).isFalse();
            assertThat(k.dwellTimeMedio().valor()).isEqualByComparingTo(media);
        }
    }

    // Property 7
    @Property(tries = 300)
    void localizacaoEFuncaoTotalDoStatus(@ForAll("status") String status,
            @ForAll("portoOpcional") String origem, @ForAll("portoOpcional") String destino,
            @ForAll("portoOpcional") String ultimo) {
        var loc = motor.derivarLocalizacaoContainer(status, origem, destino, ultimo);
        assertThat(loc).isNotNull();
        assertThat(loc.semDados()).isEqualTo(loc.valor() == null);
        String esperadoBase = switch (status) {
            case "RESERVADO", "GATE_IN", "CARREGADO" -> origem;
            case "CHEGOU", "GATE_OUT", "DEVOLVIDO" -> destino;
            case "RETIDO" -> ultimo;
            default -> "Em tr\u00e2nsito";
        };
        if ("EM_TRANSITO".equals(status)) {
            assertThat(loc.valor()).startsWith("Em tr\u00e2nsito");
        } else if (esperadoBase == null) {
            assertThat(loc.semDados()).isTrue();
        } else {
            assertThat(loc.valor()).startsWith(esperadoBase);
        }
        assertThat(motor.derivarLocalizacaoContainer(status, origem, destino, ultimo)).isEqualTo(loc);
    }

    @Provide
    Arbitrary<String> status() {
        return Arbitraries.of(STATUS);
    }

    @Provide
    Arbitrary<String> portoOpcional() {
        return Arbitraries.of("Santos", "Rotterdam", "Shanghai").injectNull(0.3);
    }

    // Property 13 (parte): metamorfica do custo de demurrage
    @Property(tries = 300)
    void avancarAConsultaEmUmDiaAumentaOCustoExatamentePelaTaxa(
            @ForAll("datas") LocalDate descarga,
            @ForAll("datas") LocalDate hoje,
            @ForAll("taxas") BigDecimal taxa,
            @ForAll("inteiros") int freeDays) {
        MovimentoContainer m = new MovimentoContainer("CHEGOU", null, descarga, null, null, freeDays, null, taxa, null);
        int usados = (int) Math.max(0, ChronoUnit.DAYS.between(descarga, hoje));
        if (usados > freeDays) {
            BigDecimal hojeCusto = motor.calcularCustos(m, hoje).custoDemurrage();
            BigDecimal amanha = motor.calcularCustos(m, hoje.plusDays(1)).custoDemurrage();
            assertThat(amanha.subtract(hojeCusto)).isEqualByComparingTo(taxa.setScale(2, RoundingMode.HALF_UP));
        }
    }

    @Provide
    Arbitrary<BigDecimal> taxas() {
        return Arbitraries.integers().between(0, 50_000).map(v -> BigDecimal.valueOf(v, 2));
    }

    @Provide
    Arbitrary<Integer> inteiros() {
        return Arbitraries.integers().between(0, 20);
    }

    // Complemento: a projecao e Sem_Dados sem data de descarga e igual ao custo de hoje + 7 dias com ela.
    @Property(tries = 200)
    void projecaoSegueAFormulaF4(@ForAll("movimentos") MovimentoContainer m, @ForAll("datas") LocalDate hoje) {
        var p = motor.calcularProjecao(m, hoje);
        if (m.descarga() == null) {
            assertThat(p.semDados()).isTrue();
        } else {
            assertThat(p.valor()).isEqualByComparingTo(motor.calcularCustos(m, hoje.plusDays(7)).custoAcumulado());
        }
    }
}
