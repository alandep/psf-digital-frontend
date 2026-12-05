package com.eip.modules.compliance.domain.motor;

import static org.assertj.core.api.Assertions.assertThat;

import com.eip.modules.compliance.domain.motor.MotorCompliance.EntradaExportacao;
import com.eip.modules.compliance.domain.motor.MotorCompliance.EntradaLicenca;
import com.eip.modules.compliance.domain.motor.MotorCompliance.LicencaResumo;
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

/** Feature: logistica-compliance-navios-containers-licencas-producao, Property 11 (Motor_Compliance side). */
class MotorComplianceDeterminismPropertyTest {

    private final MotorCompliance motor = new MotorCompliance();

    @Provide
    Arbitrary<EntradaExportacao> exportacoes() {
        return MotorComplianceGen.exportacoes();
    }

    @Provide
    Arbitrary<LocalDate> datas() {
        return MotorComplianceGen.datas();
    }

    // Feature: logistica-compliance-navios-containers-licencas-producao, Property 11: Determinismo dos motores de cálculo
    // **Validates: Requirements 15.9, 26.2**
    @Property(tries = 200)
    void mesmaEntradaEMesmaDataGeramMesmaSaidaEmCadaFuncao(
            @ForAll("exportacoes") EntradaExportacao e, @ForAll("datas") LocalDate hoje) {
        EntradaLicenca lic = e.licencasVinculadas().isEmpty() ? null : e.licencasVinculadas().get(0);
        List<LicencaResumo> resumos = e.licencasVinculadas().stream()
                .map(l -> new LicencaResumo(l.id(), l.statusPersistido(), l.validade(), null,
                        motor.executarVerificacoes(l, hoje)))
                .toList();

        Map<String, Supplier<Object>> funcoes = new LinkedHashMap<>();
        if (lic != null) {
            funcoes.put("calcularStatusEfetivo", () -> motor.calcularStatusEfetivo(lic.statusPersistido(), lic.validade(), hoje));
            funcoes.put("executarVerificacoes", () -> motor.executarVerificacoes(lic, hoje));
            funcoes.put("calcularScore", () -> motor.calcularScore(motor.executarVerificacoes(lic, hoje)));
            funcoes.put("derivarRisco", () -> motor.derivarRisco(lic.statusPersistido(),
                    motor.calcularScore(motor.executarVerificacoes(lic, hoje)).valor()));
        }
        funcoes.put("calcularKpis", () -> motor.calcularKpis(resumos, hoje));
        funcoes.put("classificarBloqueio", () -> motor.classificarBloqueio(e, hoje));
        funcoes.put("validarExportacao", () -> motor.validarExportacao(e, hoje));

        funcoes.forEach((nome, f) -> assertThat(f.get()).as(nome).isEqualTo(f.get()));
    }
}
