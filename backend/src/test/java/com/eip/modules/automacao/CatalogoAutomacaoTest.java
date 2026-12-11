package com.eip.modules.automacao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.eip.modules.automacao.domain.CatalogoAutomacao;
import com.eip.modules.automacao.domain.CatalogoAutomacao.Acao;
import com.eip.modules.automacao.domain.CatalogoAutomacao.Condicao;
import com.eip.modules.automacao.domain.CatalogoAutomacao.ConfigGatilho;
import com.eip.modules.automacao.domain.CatalogoAutomacao.Frequencia;
import com.eip.modules.automacao.domain.CatalogoAutomacao.Gatilho;
import com.eip.modules.automacao.domain.CatalogoAutomacao.RegraInvalidaException;
import com.eip.modules.automacao.domain.CatalogoAutomacao.TipoAcao;

/** Catalogo fechado de automacoes: agenda, limites de parametros e validacao de acoes. */
class CatalogoAutomacaoTest {

    private static final ZoneId SP = ZoneId.of("America/Sao_Paulo");

    @Test
    void agendaDiariaSemanalEIntervalo() {
        ZonedDateTime agora = ZonedDateTime.of(2026, 6, 10, 9, 0, 0, 0, SP); // quarta-feira
        var diaria = CatalogoAutomacao.validarGatilho(new ConfigGatilho(Gatilho.AGENDAMENTO, Frequencia.DIARIA, "08:30", null, null));
        assertThat(CatalogoAutomacao.proximaExecucao(diaria, agora)).isEqualTo(ZonedDateTime.of(2026, 6, 11, 8, 30, 0, 0, SP));
        var semanal = CatalogoAutomacao.validarGatilho(new ConfigGatilho(Gatilho.AGENDAMENTO, Frequencia.SEMANAL, "09:00", 1, null));
        assertThat(CatalogoAutomacao.proximaExecucao(semanal, agora)).isEqualTo(ZonedDateTime.of(2026, 6, 15, 9, 0, 0, 0, SP));
        var evento = CatalogoAutomacao.validarGatilho(new ConfigGatilho(Gatilho.EVENTO, null, null, null, 1));
        assertThat(evento.intervalo()).isEqualTo(5);
        assertThat(CatalogoAutomacao.proximaExecucao(
                CatalogoAutomacao.validarGatilho(new ConfigGatilho(Gatilho.WEBHOOK, null, null, null, null)), agora)).isNull();
    }

    @Test
    void parametrosLimitadosEFatoFechado() {
        var c = CatalogoAutomacao.validarCondicao(new Condicao("CERTIFICADO_VENCENDO", Map.of("dias", 9999)));
        assertThat(c.parametros()).containsEntry("dias", 180);
        assertThat(CatalogoAutomacao.descreverCondicao(c)).isEqualTo("certificado.validade <= hoje + 180d");
        assertThatThrownBy(() -> CatalogoAutomacao.validarCondicao(new Condicao("DROP TABLE", Map.of())))
                .isInstanceOf(RegraInvalidaException.class);
    }

    @Test
    void acoesValidamEmailEWebhookHttps() {
        var ok = CatalogoAutomacao.validarAcoes(List.of(new Acao(TipoAcao.EMAIL, null, null, List.of("A@B.com", "a@b.com"), null)));
        assertThat(ok.get(0).destinatarios()).containsExactly("a@b.com");
        assertThatThrownBy(() -> CatalogoAutomacao.validarAcoes(List.of(new Acao(TipoAcao.WEBHOOK, null, null, List.of(), "http://x.com"))))
                .isInstanceOf(RegraInvalidaException.class);
        assertThatThrownBy(() -> CatalogoAutomacao.validarAcoes(List.of(new Acao(TipoAcao.EMAIL, null, null, List.of("nao-e-email"), null))))
                .isInstanceOf(RegraInvalidaException.class);
    }
}
