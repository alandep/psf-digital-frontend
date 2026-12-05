package com.eip.modules.compliance.domain.motor;

import static org.assertj.core.api.Assertions.assertThat;

import com.eip.modules.compliance.domain.motor.MotorCompliance.EntradaLicenca;
import com.eip.modules.compliance.domain.motor.MotorCompliance.StatusLicenca;
import com.eip.modules.compliance.domain.motor.MotorCompliance.StatusVerificacao;
import com.eip.modules.compliance.domain.motor.MotorCompliance.TipoVerificacao;
import com.eip.modules.compliance.domain.motor.MotorCompliance.Verificacao;
import java.time.LocalDate;
import java.util.List;
import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.Combinators;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;

/** Feature: logistica-compliance-navios-containers-licencas-producao, Properties 12 and 10. */
class MotorComplianceStatusScorePropertyTest {

    private final MotorCompliance motor = new MotorCompliance();

    @Provide
    Arbitrary<LocalDate> datas() {
        return MotorComplianceGen.datas();
    }

    @Provide
    Arbitrary<LocalDate> datasOpcionais() {
        return MotorComplianceGen.datasOpcionais();
    }

    @Provide
    Arbitrary<StatusLicenca> status() {
        return MotorComplianceGen.status();
    }

    @Provide
    Arbitrary<EntradaLicenca> licencas() {
        return MotorComplianceGen.licencas();
    }

    @Provide
    Arbitrary<List<Verificacao>> verificacoes() {
        return Combinators.combine(Arbitraries.of(TipoVerificacao.class),
                Arbitraries.of(StatusVerificacao.class), Arbitraries.of(true, false))
                .as((t, s, a) -> new Verificacao(t, s, a, List.of()))
                .list().ofMaxSize(8);
    }

    // Feature: logistica-compliance-navios-containers-licencas-producao, Property 12: Status efetivo da licença por data de consulta
    // **Validates: Requirements 15.1**
    @Property(tries = 300)
    void statusEfetivoSegueF6(
            @ForAll("status") StatusLicenca persistido,
            @ForAll("datasOpcionais") LocalDate validade,
            @ForAll("datas") LocalDate hoje) {
        boolean vencivel = persistido == StatusLicenca.ATIVA || persistido == StatusLicenca.PENDENTE
                || persistido == StatusLicenca.EM_RENOVACAO;
        StatusLicenca esperado = vencivel && validade != null && validade.isBefore(hoje)
                ? StatusLicenca.VENCIDA
                : persistido;
        assertThat(motor.calcularStatusEfetivo(persistido, validade, hoje)).isEqualTo(esperado);
    }

    // Feature: logistica-compliance-navios-containers-licencas-producao, Property 10: Cálculo agregado de score de compliance
    // **Validates: Requirements 15.6, 15.8, 16.1**
    @Property(tries = 300)
    void scoreSegueF8SobreVerificacoes(@ForAll("verificacoes") List<Verificacao> vs) {
        int den = 0;
        int num = 0;
        for (Verificacao v : vs) {
            if (v.aplicavel()) {
                den += v.tipo().peso();
                if (v.status() == StatusVerificacao.CONFORME) {
                    num += v.tipo().peso();
                }
            }
        }
        var score = motor.calcularScore(vs);
        if (den == 0) {
            assertThat(score.semDados()).isTrue();
            assertThat(score.valor()).isNull();
        } else {
            assertThat(score.semDados()).isFalse();
            assertThat(score.valor()).isEqualTo((200 * num + den) / (2 * den));
            assertThat(score.valor()).isBetween(0, 100);
        }
    }

    // Feature: logistica-compliance-navios-containers-licencas-producao, Property 10: Cálculo agregado de score de compliance
    // **Validates: Requirements 15.6, 15.8, 16.1**
    @Property(tries = 200)
    void scoreDaLicencaUsaAsSeisVerificacoes(@ForAll("licencas") EntradaLicenca e, @ForAll("datas") LocalDate hoje) {
        List<Verificacao> vs = motor.executarVerificacoes(e, hoje);
        assertThat(vs).extracting(Verificacao::tipo).containsExactly(TipoVerificacao.values());
        // Documentação, Validade, Dados obrigatórios e Restrições são sempre aplicáveis, logo há score.
        assertThat(motor.calcularScore(vs).semDados()).isFalse();
        // Validade só é conforme com validade posterior à data de consulta (A3).
        Verificacao validade = vs.get(TipoVerificacao.VALIDADE.ordinal());
        boolean conforme = e.validade() != null && e.validade().isAfter(hoje);
        assertThat(validade.status() == StatusVerificacao.CONFORME).isEqualTo(conforme);
    }
}
