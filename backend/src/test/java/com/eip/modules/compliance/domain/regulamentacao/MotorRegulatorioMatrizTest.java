package com.eip.modules.compliance.domain.regulamentacao;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.eip.modules.compliance.domain.model.Criticidade;
import com.eip.modules.compliance.domain.model.RegulamentacaoStatus;
import com.eip.modules.compliance.domain.regulamentacao.MotorRegulatorio.DadosOperacionais;
import com.eip.modules.compliance.domain.regulamentacao.MotorRegulatorio.EntradaImpacto;
import com.eip.modules.compliance.domain.regulamentacao.MotorRegulatorio.EntradaMatriz;
import com.eip.modules.compliance.domain.regulamentacao.MotorRegulatorio.LinhaMatriz;
import com.eip.modules.compliance.domain.regulamentacao.MotorRegulatorio.RegistroOperacional;

/** Formulas R3, R4 e R5 do Motor_Regulatorio. */
class MotorRegulatorioMatrizTest {

    private static final LocalDate HOJE = LocalDate.of(2026, 6, 1);

    @Test
    void parSemRegraEhSemDados() {
        LinhaMatriz l = MotorRegulatorio.calcularLinhaMatriz(new EntradaMatriz(false, 0, 0, 0, 0, 0, false, 2, 1));
        assertThat(l.permitido()).isNull();
        assertThat(l.compliance()).isNull();
        assertThat(l.semDados()).isEqualTo(MotorRegulatorio.MOTIVO_SEM_REGRA);
        assertThat(l.certificados()).isEqualTo(2);
    }

    @Test
    void embargoBloqueiaEhCritico() {
        LinhaMatriz l = MotorRegulatorio.calcularLinhaMatriz(new EntradaMatriz(true, 0, 1, 1, 0, 0, false, 0, 0));
        assertThat(l.permitido()).isEqualTo("NAO");
        assertThat(l.compliance()).isEqualTo("NAO_CONFORME");
        assertThat(l.risco()).isEqualTo(Criticidade.CRITICA);
    }

    @Test
    void exigenciaSemCoberturaEhCondicionalPendente() {
        LinhaMatriz l = MotorRegulatorio.calcularLinhaMatriz(new EntradaMatriz(false, 0, 0, 2, 1, 0, false, 1, 0));
        assertThat(l.permitido()).isEqualTo("CONDICIONAL");
        assertThat(l.compliance()).isEqualTo("PENDENTE");
        assertThat(l.risco()).isEqualTo(Criticidade.ALTA);
    }

    @Test
    void regulamentacaoSemExigenciaEhPermitidoConforme() {
        LinhaMatriz l = MotorRegulatorio.calcularLinhaMatriz(new EntradaMatriz(false, 0, 1, 0, 0, 0, false, 0, 0));
        assertThat(l.permitido()).isEqualTo("SIM");
        assertThat(l.compliance()).isEqualTo("CONFORME");
        assertThat(l.risco()).isEqualTo(Criticidade.BAIXA);
    }

    @Test
    void scoreRespeitaLimitesEStatus() {
        assertThat(MotorRegulatorio.calcularScoreRisco(Criticidade.CRITICA, RegulamentacaoStatus.ATIVA, 100, 100))
                .isEqualTo(100);
        assertThat(MotorRegulatorio.calcularScoreRisco(Criticidade.BAIXA, RegulamentacaoStatus.ATIVA, 0, 0))
                .isEqualTo(10);
        assertThat(MotorRegulatorio.calcularScoreRisco(Criticidade.ALTA, RegulamentacaoStatus.SUSPENSA, 1, 0))
                .isEqualTo(29);
    }

    @Test
    void impactoPorPrefixoDeNcmEPaisEhIdempotente() {
        EntradaImpacto r = new EntradaImpacto("r1", "CN", HOJE.minusDays(10), null, List.of(), List.of("1201"),
                List.of());
        DadosOperacionais d = new DadosOperacionais(
                List.of(new RegistroOperacional("e1", "EXP-1", "CN", "1201.90.00", null),
                        new RegistroOperacional("e2", "EXP-2", "US", "1201.90.00", null)),
                List.of(), List.of(), List.of());
        var a = MotorRegulatorio.calcularMotorImpacto(r, d, HOJE);
        var b = MotorRegulatorio.calcularMotorImpacto(r, d, HOJE);
        assertThat(a.exportacoesAfetadas()).extracting(MotorRegulatorio.RegistroAfetado::id).containsExactly("e1");
        assertThat(a).isEqualTo(b);
        assertThat(a.custoEstimado().semDados()).isTrue();
    }
}
