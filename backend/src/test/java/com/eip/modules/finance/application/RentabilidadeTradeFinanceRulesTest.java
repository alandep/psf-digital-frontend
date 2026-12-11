package com.eip.modules.finance.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.eip.modules.finance.domain.port.out.SimuladorRentabilidadePort.Historico;

/** Regras puras do Simulador, Cenários e Trade Finance (rodada 10). */
class RentabilidadeTradeFinanceRulesTest {

    private static final UUID SOJA = UUID.randomUUID();
    private static final UUID MILHO = UUID.randomUUID();

    private static BigDecimal bd(String v) {
        return new BigDecimal(v);
    }

    private static Historico h(UUID p, String pais, String valor, String custo, String frete) {
        return new Historico(p, pais, "USD", bd(valor), custo == null ? null : bd(custo), frete == null ? null : bd(frete),
                null, null, "USD");
    }

    @Test
    void proporcoesUsamMesmoProdutoEDestinoQuandoExistem() {
        var hist = List.of(h(SOJA, "China", "1000", "700", "100"), h(SOJA, "Alemanha", "1000", "900", "300"),
                h(MILHO, "China", "1000", "500", null));
        var p = SimuladorRentabilidadeService.proporcoes(hist, SOJA, "china", "USD");
        assertThat(p.amostras()).isEqualTo(1);
        assertThat(p.base()).isEqualTo("mesmo produto e destino");
        assertThat(p.logistico()).isEqualByComparingTo("0.1");
        assertThat(p.produto()).isEqualByComparingTo("0.6");
    }

    @Test
    void proporcoesCaemParaTodasAsExportacoesESemHistoricoFicamVazias() {
        var hist = List.of(h(MILHO, "China", "1000", "500", null));
        var p = SimuladorRentabilidadeService.proporcoes(hist, SOJA, "Chile", "USD");
        assertThat(p.base()).isEqualTo("todas as exporta\u00e7\u00f5es");
        assertThat(p.produto()).isEqualByComparingTo("0.5");
        var vazio = SimuladorRentabilidadeService.proporcoes(hist, SOJA, "Chile", "EUR");
        assertThat(vazio.amostras()).isZero();
        assertThat(vazio.produto()).isNull();
    }

    @Test
    void fobNaoCobraFreteNemSeguroECifCobra() {
        var custos = new SimuladorRentabilidadeService.Custos(bd("1000"), bd("200"), bd("50"), bd("30"), null, null, null);
        var e = new SimuladorRentabilidadeService.Entrada(SOJA, bd("10"), "ton", bd("100"), "USD", "FOB", null, "China",
                bd("5"), custos, null, null);
        var semHist = SimuladorRentabilidadeService.proporcoes(List.of(), SOJA, "China", "USD");
        Map<String, Object> fob = SimuladorRentabilidadeService.calcular(e, "FOB", bd("5"), semHist, null);
        assertThat((BigDecimal) fob.get("receita")).isEqualByComparingTo("5000");
        assertThat((BigDecimal) fob.get("custosLogisticos")).isEqualByComparingTo("0");
        assertThat((BigDecimal) fob.get("seguro")).isEqualByComparingTo("0");
        assertThat((BigDecimal) fob.get("custoTotal")).isEqualByComparingTo("1050");
        Map<String, Object> cif = SimuladorRentabilidadeService.calcular(e, "CIF", bd("5"), semHist, null);
        assertThat((BigDecimal) cif.get("custoTotal")).isEqualByComparingTo("1280");
        assertThat((BigDecimal) cif.get("margemPercentual")).isEqualByComparingTo("74.40");
    }

    @Test
    void impostoDoCatalogoEAvisoSemHistorico() {
        var e = new SimuladorRentabilidadeService.Entrada(SOJA, bd("1"), "ton", bd("1000"), "BRL", "FOB", null, "China",
                BigDecimal.ONE, null, null, null);
        var semHist = SimuladorRentabilidadeService.proporcoes(List.of(), SOJA, "China", "BRL");
        Map<String, Object> r = SimuladorRentabilidadeService.calcular(e, "FOB", BigDecimal.ONE, semHist, bd("9"));
        assertThat((BigDecimal) r.get("impostos")).isEqualByComparingTo("90");
        assertThat((List<?>) r.get("avisos")).isNotEmpty();
    }

    @Test
    void riscoECalculoDosCenarios() {
        assertThat(CenariosRentabilidadeService.risco(bd("30"))).isEqualTo("Baixo");
        assertThat(CenariosRentabilidadeService.risco(bd("20"))).isEqualTo("M\u00e9dio");
        assertThat(CenariosRentabilidadeService.risco(bd("10"))).isEqualTo("Alto");
        assertThat(CenariosRentabilidadeService.risco(bd("9.99"))).isEqualTo("Cr\u00edtico");
        BigDecimal[] r = CenariosRentabilidadeService.calcular(bd("100"), bd("10"), bd("100"), bd("500"), null);
        assertThat(r[0]).isEqualByComparingTo("1000");
        assertThat(r[1]).isEqualByComparingTo("600");
        assertThat(r[3]).isEqualByComparingTo("40");
    }

    @Test
    void transicoesDeStatusDoTradeFinance() {
        assertThat(TradeFinanceService.transicaoValida("EM_NEGOCIACAO", "ATIVA")).isTrue();
        assertThat(TradeFinanceService.transicaoValida("PENDENTE", "UTILIZADA")).isFalse();
        assertThat(TradeFinanceService.transicaoValida("ATIVA", "UTILIZADA")).isTrue();
        assertThat(TradeFinanceService.transicaoValida("CANCELADA", "ATIVA")).isFalse();
        assertThat(TradeFinanceService.transicaoValida("UTILIZADA", "UTILIZADA")).isTrue();
    }

    @Test
    void vencidaEDerivadaDoVencimento() {
        LocalDate hoje = LocalDate.of(2026, 5, 10);
        assertThat(TradeFinanceService.statusExibido("ATIVA", hoje.minusDays(1), hoje)).isEqualTo("VENCIDA");
        assertThat(TradeFinanceService.statusExibido("UTILIZADA", hoje.minusDays(1), hoje)).isEqualTo("UTILIZADA");
        assertThat(TradeFinanceService.statusExibido("ATIVA", hoje, hoje)).isEqualTo("ATIVA");
    }
}
