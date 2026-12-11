package com.eip.modules.superadmin.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.eip.modules.superadmin.application.SaasPainelService.Etapa;
import com.eip.modules.superadmin.domain.port.out.SaasPainelPort.Tenant;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class SaasRegrasTest {

    private static Tenant t(String valor, String cupom, Integer ciclos, String intervalo) {
        return new Tenant(UUID.randomUUID(), "Empresa", null, "BUSINESS", "EIP Business", "ACTIVE", new BigDecimal(valor),
                cupom == null ? null : new BigDecimal(cupom), ciclos, intervalo, null, null, true, 3);
    }

    @Test
    void mrrUsaCupomVigenteENormalizaIntervalo() {
        assertThat(SaasPainelService.mrrMensal(t("2490.00", null, null, "MONTHLY"))).isEqualByComparingTo("2490.00");
        assertThat(SaasPainelService.mrrMensal(t("2490.00", "1990.00", 2, "MONTHLY"))).isEqualByComparingTo("1990.00");
        assertThat(SaasPainelService.mrrMensal(t("2490.00", "1990.00", 0, "MONTHLY"))).isEqualByComparingTo("2490.00");
        assertThat(SaasPainelService.mrrMensal(t("24000.00", null, null, "ANNUAL"))).isEqualByComparingTo("2000.00");
    }

    @Test
    void churnScoreBreakEvenEVariacao() {
        assertThat(SaasPainelService.churnPct(2, 98)).isEqualTo(2.0);
        assertThat(SaasPainelService.churnPct(0, 0)).isZero();
        assertThat(SaasPainelService.score(87)).isEqualTo("GREEN");
        assertThat(SaasPainelService.score(45)).isEqualTo("YELLOW");
        assertThat(SaasPainelService.score(10)).isEqualTo("RED");
        assertThat(SaasPainelService.score(null)).isEqualTo("SEM_RECEITA");
        // margem 191.232 para 100 clientes -> 1.912,32 por cliente; 70.000 / 1.912,32 = 36,6 -> 37
        assertThat(SaasPainelService.breakEven(new BigDecimal("70000"), new BigDecimal("191232"), 100)).isEqualTo(37L);
        assertThat(SaasPainelService.breakEven(new BigDecimal("70000"), new BigDecimal("-1"), 100)).isNull();
        assertThat(SaasPainelService.variacao(54, 50)).isEqualTo(8.0);
        assertThat(SaasPainelService.variacao(5, 0)).isNull();
    }

    @Test
    void funilCalculaConversaoSobreAEtapaAnterior() {
        var l = SaasPainelService.etapas(List.of(new Etapa("a", "A", 200, null), new Etapa("b", "B", 50, null),
                new Etapa("c", "C", 0, null), new Etapa("d", "D", 0, null)));
        assertThat(l.get(0).conversaoPct()).isNull();
        assertThat(l.get(1).conversaoPct()).isEqualTo(25);
        assertThat(l.get(2).conversaoPct()).isZero();
        assertThat(l.get(3).conversaoPct()).isNull();
    }

    @Test
    void eventosFormatamDetalheEPeriodo() {
        assertThat(EventosProdutoService.detalhe("AI|TRANSLATION|540")).isEqualTo("Tradu\u00e7\u00e3o IA \u2022 540 tokens");
        assertThat(EventosProdutoService.detalhe("AI|CHAT|0")).isEqualTo("Assistente de IA");
        assertThat(EventosProdutoService.detalhe("{\"plano\":\"BUSINESS\"}")).isEqualTo("plano: BUSINESS");
        assertThat(EventosProdutoService.dias(7)).isEqualTo(7);
        assertThat(EventosProdutoService.dias(365)).isEqualTo(30);
        assertThat(EventosProdutoService.rotulo("FIRST_EXPORT_CREATED")).isEqualTo("Primeira exporta\u00e7\u00e3o");
    }
}
