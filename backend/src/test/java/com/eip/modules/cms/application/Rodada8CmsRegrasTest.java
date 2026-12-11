package com.eip.modules.cms.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class Rodada8CmsRegrasTest {

    @Test
    void receitaPorModeloDeCobranca() {
        assertThat(PublicidadeGestaoService.receita("CPM", new BigDecimal("40.00"), 48_200, 1_240, "ACTIVE")).isEqualByComparingTo("1928.00");
        assertThat(PublicidadeGestaoService.receita("CPC", new BigDecimal("2.50"), 48_200, 1_240, "ACTIVE")).isEqualByComparingTo("3100.00");
        assertThat(PublicidadeGestaoService.receita("FIXO", new BigDecimal("18400"), 0, 0, "ACTIVE")).isEqualByComparingTo("18400.00");
        // Valor fixo so conta depois de a campanha ser ativada.
        assertThat(PublicidadeGestaoService.receita("FIXO", new BigDecimal("18400"), 0, 0, "DRAFT")).isEqualByComparingTo("0");
        assertThat(PublicidadeGestaoService.ctr(1_240, 48_200)).isEqualTo(2.57);
        assertThat(PublicidadeGestaoService.ctr(5, 0)).isZero();
    }

    @Test
    void urlDeDestinoValidadaECompletada() {
        Map<String, String> e = new LinkedHashMap<>();
        assertThat(PublicidadeGestaoService.url("msc.com/rotas", "u", e, true)).isEqualTo("https://msc.com/rotas");
        assertThat(PublicidadeGestaoService.url("javascript:alert(1)", "u", e, true)).isNull();
        assertThat(e).containsKey("u");
        Map<String, String> e2 = new LinkedHashMap<>();
        assertThat(PublicidadeGestaoService.url("", "u", e2, false)).isNull();
        assertThat(e2).isEmpty();
    }

    @Test
    void impressoesEClicksSaoDesduplicadosPorVisitante() {
        var s = new PublicidadeGestaoService(null, null, null, null);
        assertThat(s.primeiraVez("i:1.2.3.4|9:c1", 60_000)).isTrue();
        assertThat(s.primeiraVez("i:1.2.3.4|9:c1", 60_000)).isFalse();
        assertThat(s.primeiraVez("i:5.6.7.8|9:c1", 60_000)).isTrue();
    }
}
