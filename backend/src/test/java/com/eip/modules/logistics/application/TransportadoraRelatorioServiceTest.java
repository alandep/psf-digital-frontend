package com.eip.modules.logistics.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.eip.modules.logistics.api.Indicador;
import com.eip.modules.logistics.application.TransportadoraApplicationService.Filtro;
import com.eip.modules.logistics.application.TransportadoraApplicationService.Kpis;
import com.eip.modules.logistics.application.TransportadoraApplicationService.TransportadoraAvaliada;
import com.eip.modules.logistics.domain.port.out.TransportadoraConsultaPort.TransportadoraLinha;
import com.eip.modules.logistics.domain.port.out.TransportadoraPdfPort.Kpi;
import com.eip.modules.logistics.domain.port.out.TransportadoraPdfPort.Linha;

class TransportadoraRelatorioServiceTest {

    private static TransportadoraLinha t() {
        return new TransportadoraLinha(UUID.randomUUID(), "Alfa Transportes", "Alfa", "12345678000195",
                "RODOVIÁRIO", "BR", "SP", "Santos", "ATIVA");
    }

    @Test
    void linhaComValoresFormatados() {
        TransportadoraAvaliada a = new TransportadoraAvaliada(t(), Indicador.de(88),
                Indicador.de(new BigDecimal("95.5")), Indicador.de(new BigDecimal("1234.5")), 4);

        List<Linha> linhas = TransportadoraRelatorioService.linhas(List.of(a));

        assertThat(linhas).containsExactly(new Linha("Alfa Transportes", "Alfa", "12.345.678/0001-95",
                "RODOVIÁRIO", "Santos / SP / BR", "ATIVA", "88", "95,5%", "1.234,50", "4"));
    }

    @Test
    void indicadoresSemDadosAparecemComoSemDados() {
        TransportadoraAvaliada a = new TransportadoraAvaliada(t(), Indicador.semDados("a"),
                Indicador.semDados("b"), Indicador.semDados("c"), 0);

        Linha l = TransportadoraRelatorioService.linhas(List.of(a)).get(0);

        assertThat(l.score()).isEqualTo("Sem dados");
        assertThat(l.sla()).isEqualTo("Sem dados");
        assertThat(l.custoPorTonelada()).isEqualTo("Sem dados");
        assertThat(l.totalEntregas()).isEqualTo("0");
    }

    @Test
    void kpisDoConjunto() {
        List<Kpi> kpis = TransportadoraRelatorioService.kpis(new Kpis(5, 4, 3, Indicador.de(70),
                Indicador.semDados("s"), Indicador.de(new BigDecimal("12.3"))));

        assertThat(kpis).containsExactly(
                new Kpi("Total de transportadoras", "5"),
                new Kpi("Transportadoras ativas", "4"),
                new Kpi("Transportadoras com entregas", "3"),
                new Kpi("Score médio", "70"),
                new Kpi("SLA médio", "Sem dados"),
                new Kpi("Custo médio por tonelada (BRL)", "12,30"));
    }

    @Test
    void descricaoDosFiltros() {
        assertThat(TransportadoraRelatorioService.descrever(new Filtro(null, null, null, null, null, null)))
                .isEqualTo("Nenhum");
        assertThat(TransportadoraRelatorioService.descrever(
                new Filtro("alfa", null, "ATIVA", "SP", 50, new BigDecimal("100"))))
                .isEqualTo("q=alfa, status=ATIVA, state=SP, minScore=50, maxCostPerTon=100");
    }
}
