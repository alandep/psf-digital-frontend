package com.eip.modules.compliance.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.eip.modules.compliance.application.LicencaFiltroMotor.Candidata;
import com.eip.modules.compliance.application.LicencaFiltroMotor.Filtro;
import com.eip.modules.compliance.domain.motor.MotorCompliance;
import com.eip.modules.compliance.domain.motor.MotorCompliance.KpisLicencas;
import com.eip.modules.compliance.domain.motor.MotorCompliance.LicencaResumo;
import com.eip.modules.compliance.domain.motor.MotorCompliance.Risco;
import com.eip.modules.compliance.domain.motor.MotorCompliance.StatusLicenca;

import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;

/**
 * Feature: logistica-compliance-navios-containers-licencas-producao, Property 20: invariante de soma por status
 * efetivo e Dado_Real nunca inventado (parte do filtro de validade e do invariante de status).
 *
 * <p>**Validates: Requirements 10.3, 10.9**
 */
class LicencaFiltroStatusPropertyTest {

    private static final LocalDate BASE = LocalDate.of(2025, 1, 1);
    private final MotorCompliance motor = new MotorCompliance();

    @Provide
    Arbitrary<LocalDate> datas() {
        return Arbitraries.integers().between(0, 400).map(BASE::plusDays);
    }

    @Provide
    Arbitrary<List<LocalDate>> validades() {
        return datas().list().ofMaxSize(40);
    }

    private static Candidata candidata(LocalDate validade) {
        return new Candidata("x", "EXPORTACAO", StatusLicenca.ATIVA, UUID.randomUUID(), "BR", Risco.BAIXO, validade);
    }

    /** O filtro de validade inclui os dois limites e exclui o que fica fora do intervalo. */
    @Property(tries = 200)
    void filtroDeValidadeIncluiOsDoisLimites(@ForAll("datas") LocalDate a, @ForAll("datas") LocalDate b,
            @ForAll("validades") List<LocalDate> validades) {
        LocalDate inicio = a.isAfter(b) ? b : a;
        LocalDate fim = a.isAfter(b) ? a : b;
        Filtro f = new Filtro(null, null, null, null, null, null, inicio, fim);
        assertThat(LicencaFiltroMotor.atende(f, candidata(inicio))).isTrue();
        assertThat(LicencaFiltroMotor.atende(f, candidata(fim))).isTrue();
        assertThat(LicencaFiltroMotor.atende(f, candidata(inicio.minusDays(1)))).isFalse();
        assertThat(LicencaFiltroMotor.atende(f, candidata(fim.plusDays(1)))).isFalse();
        for (LocalDate v : validades) {
            boolean dentro = !v.isBefore(inicio) && !v.isAfter(fim);
            assertThat(LicencaFiltroMotor.atende(f, candidata(v))).isEqualTo(dentro);
        }
    }

    /** Intervalo invertido e detectado; intervalo valido ou aberto nao. */
    @Property(tries = 100)
    void intervaloInvertidoEDetectado(@ForAll("datas") LocalDate a, @ForAll("datas") LocalDate b) {
        Filtro f = new Filtro(null, null, null, null, null, null, a, b);
        assertThat(LicencaFiltroMotor.intervaloInvalido(f)).isEqualTo(a.isAfter(b));
        assertThat(LicencaFiltroMotor.intervaloInvalido(new Filtro(null, null, null, null, null, null, a, null)))
                .isFalse();
    }

    /** A soma por status efetivo e o total, e cada licenca cai em exatamente um status (Formula F7). */
    @Property(tries = 200)
    void somaPorStatusEfetivoIgualAoTotal(@ForAll("validades") List<LocalDate> validades,
            @ForAll("datas") LocalDate hoje,
            @ForAll("statusLista") List<StatusLicenca> status) {
        List<LicencaResumo> resumos = new ArrayList<>();
        int n = Math.min(validades.size(), status.size());
        for (int i = 0; i < n; i++) {
            resumos.add(new LicencaResumo("l" + i, status.get(i), validades.get(i), null, List.of()));
        }
        KpisLicencas k = motor.calcularKpis(resumos, hoje);
        assertThat(k.total()).isEqualTo(n);
        assertThat(k.porStatus().values().stream().mapToLong(Long::longValue).sum()).isEqualTo(n);
        long vencidasEsperadas = 0;
        for (LicencaResumo r : resumos) {
            if (motor.calcularStatusEfetivo(r.statusPersistido(), r.validade(), hoje) == StatusLicenca.VENCIDA) {
                vencidasEsperadas++;
            }
        }
        assertThat(k.vencidas()).isEqualTo(vencidasEsperadas);
    }

    @Provide
    Arbitrary<List<StatusLicenca>> statusLista() {
        return Arbitraries.of(StatusLicenca.values()).list().ofMaxSize(40);
    }
}
