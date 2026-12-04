package com.eip.modules.logistics.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.eip.modules.logistics.api.MotorIndicadoresService.AlternativaRota;
import com.eip.modules.logistics.api.MotorIndicadoresService.CandidatoTransportadora;
import com.eip.modules.logistics.api.MotorIndicadoresService.CargaFrete;
import com.eip.modules.logistics.api.MotorIndicadoresService.Entrega;
import com.eip.modules.logistics.api.MotorIndicadoresService.HistoricoRota;
import com.eip.modules.logistics.domain.model.LogisticsContract.CongestionLevel;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class MotorIndicadoresPortosTransportadorasTest {

    private final MotorIndicadoresService motor = new MotorIndicadoresService();

    private static BigDecimal bd(String v) {
        return new BigDecimal(v);
    }

    // ---- porto
    @Test
    void scorePortoSemHistoricoEhSemDados() {
        assertTrue(motor.calcularScoreLogisticoPorto(0, 1.0, 0.5, 0.1, 1.0).semDados());
    }

    @Test
    void scorePortoPerfeitoEPiorCaso() {
        assertEquals(100, motor.calcularScoreLogisticoPorto(3, 0.0, 0.0, 0.0, 1.0).valor());
        assertEquals(0, motor.calcularScoreLogisticoPorto(3, 99.0, 5.0, 2.0, 0.0).valor());
    }

    @Test
    void scorePortoRenormalizaComponentesAusentes() {
        // only cadastro informed (1.0) -> 100; no invented values for the others
        assertEquals(100, motor.calcularScoreLogisticoPorto(2, null, null, null, 1.0).valor());
        // espera 3.5/7 -> 0.5*30 + cadastro 15 = 30 over 45 -> 66.67 -> 67
        assertEquals(67, motor.calcularScoreLogisticoPorto(2, 3.5, null, null, 1.0).valor());
    }

    @Test
    void congestionamentoSemCapacidadeEDivisaoPorZero() {
        assertTrue(motor.derivarCongestionamento(5, null).semDados());
        assertTrue(motor.derivarCongestionamento(5, 0).semDados());
        assertTrue(motor.derivarCongestionamento(5, -1).semDados());
        assertTrue(motor.calcularOcupacao(5, 0).semDados());
    }

    @Test
    void congestionamentoNosLimites() {
        assertEquals(CongestionLevel.LOW, motor.derivarCongestionamento(49, 100).valor());
        assertEquals(CongestionLevel.MEDIUM, motor.derivarCongestionamento(50, 100).valor());
        assertEquals(CongestionLevel.HIGH, motor.derivarCongestionamento(75, 100).valor());
        assertEquals(CongestionLevel.CRITICAL, motor.derivarCongestionamento(90, 100).valor());
        assertEquals(CongestionLevel.CRITICAL, motor.derivarCongestionamento(500, 100).valor());
    }

    // ---- transportadora
    @Test
    void slaContaApenasEntregasComEtaEAta() {
        LocalDate eta = LocalDate.of(2025, 1, 10);
        List<Entrega> e = List.of(
                new Entrega(eta, eta),
                new Entrega(eta, eta.minusDays(1)),
                new Entrega(eta, eta.plusDays(1)),
                new Entrega(null, eta),
                new Entrega(eta, null));
        assertEquals(bd("66.67"), motor.calcularSla(e).valor());
    }

    @Test
    void slaSemEntregasEhSemDados() {
        assertTrue(motor.calcularSla(List.of()).semDados());
        assertTrue(motor.calcularSla(null).semDados());
    }

    @Test
    void custoPorToneladaSomaECorrigeUnidade() {
        List<CargaFrete> c = List.of(
                new CargaFrete(bd("1000"), bd("10")),
                new CargaFrete(bd("500"), motor.converterParaToneladas(bd("10000"), "KG")));
        assertEquals(bd("75.00"), motor.calcularCustoPorTonelada(c).valor());
        assertNull(motor.converterParaToneladas(bd("1"), "XYZ"));
    }

    @Test
    void custoPorToneladaDivisaoPorZeroEhSemDados() {
        assertTrue(motor.calcularCustoPorTonelada(List.of(new CargaFrete(bd("100"), BigDecimal.ZERO))).semDados());
        assertTrue(motor.calcularCustoPorTonelada(List.of()).semDados());
    }

    @Test
    void scoreTransportadora() {
        assertTrue(motor.calcularScoreTransportadora(0, bd("100"), bd("10"), bd("10")).semDados());
        assertEquals(100, motor.calcularScoreTransportadora(5, bd("100"), bd("10"), bd("10")).valor());
        // sla 50 -> 30; custo ref 10 / 20 = 0.5 -> 20; total 50
        assertEquals(50, motor.calcularScoreTransportadora(5, bd("50"), bd("20"), bd("10")).valor());
        // no cost info: only punctuality
        assertEquals(80, motor.calcularScoreTransportadora(5, bd("80"), null, null).valor());
        // zero cost does not divide by zero
        assertEquals(100, motor.calcularScoreTransportadora(5, bd("100"), BigDecimal.ZERO, bd("10")).valor());
    }

    // ---- alternativas
    private static HistoricoRota h(String porto, String custo, Integer dias, int atraso) {
        return new HistoricoRota(porto, "Porto " + porto, "R1", custo == null ? null : bd(custo), dias, atraso);
    }

    @Test
    void alternativasAmostraInsuficienteEhSemDados() {
        List<HistoricoRota> hist = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            hist.add(h("A", "100", 10, 0));
        }
        Indicador<?> r = motor.montarAlternativasRota(hist);
        assertTrue(r.semDados());
        assertEquals("Histórico insuficiente para simular esta rota", r.motivo());
        assertTrue(motor.montarAlternativasRota(null).semDados());
    }

    @Test
    void alternativasOrdenadasEComDesempateEstavel() {
        List<HistoricoRota> hist = List.of(
                h("B", "100", 10, 0), h("B", "100", 10, 0),
                h("A", "100", 10, 0), h("A", "100", 10, 0),
                h("C", "50", 20, 3), h("C", "70", null, 0));
        var r = motor.montarAlternativasRota(hist).valor();
        assertEquals(6, r.amostraTotal());
        // A and B tie on risk/cost/time -> portoId asc; C has risk 0.5 -> last
        assertEquals(List.of("A", "B", "C"), r.alternativas().stream().map(AlternativaRota::portoId).toList());
        assertEquals("A", r.melhor().portoId());
        AlternativaRota c = r.alternativas().get(2);
        assertEquals(bd("60.00"), c.custoMedio());
        assertEquals(bd("20.00"), c.tempoMedioDias());
        assertEquals(bd("0.5000"), c.risco());
        // deterministic regardless of input order
        List<HistoricoRota> inv = new ArrayList<>(hist);
        java.util.Collections.reverse(inv);
        assertEquals(r.alternativas(), motor.montarAlternativasRota(inv).valor().alternativas());
    }

    @Test
    void alternativasSemCustoNemTempoNaoInventamValores() {
        List<HistoricoRota> hist = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            hist.add(h("A", null, null, 0));
        }
        AlternativaRota a = motor.montarAlternativasRota(hist).valor().melhor();
        assertNull(a.custoMedio());
        assertNull(a.tempoMedioDias());
    }

    // ---- ranking
    @Test
    void rankingSemCandidatoQualificadoEhSemDados() {
        var r = motor.montarRankingTransportadoras(List.of(
                new CandidatoTransportadora("1", "A", true, 4, 4, bd("10"), true),
                new CandidatoTransportadora("2", "B", false, 10, 10, bd("10"), true)));
        assertTrue(r.semDados());
        assertEquals("Histórico insuficiente para simular este transporte", r.motivo());
        assertTrue(motor.montarRankingTransportadoras(null).semDados());
    }

    @Test
    void rankingOrdenaPorSlaCustoEId() {
        var r = motor.montarRankingTransportadoras(List.of(
                new CandidatoTransportadora("3", "C", true, 10, 10, bd("20"), null),
                new CandidatoTransportadora("2", "B", true, 10, 10, bd("20"), true),
                new CandidatoTransportadora("1", "A", true, 10, 9, bd("5"), true),
                new CandidatoTransportadora("4", "D", true, 10, 10, bd("10"), true),
                new CandidatoTransportadora("5", "E", true, 10, 10, null, true)));
        assertFalse(r.semDados());
        assertEquals(List.of("4", "2", "3", "5", "1"), r.valor().stream().map(i -> i.id()).toList());
        assertEquals(1, r.valor().get(0).posicao());
        assertEquals(bd("90.00"), r.valor().get(4).sla());
        assertNull(r.valor().get(2).disponibilidade());
    }
}
