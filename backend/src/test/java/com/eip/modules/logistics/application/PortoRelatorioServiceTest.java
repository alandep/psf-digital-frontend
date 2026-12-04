package com.eip.modules.logistics.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.eip.modules.logistics.api.Indicador;
import com.eip.modules.logistics.application.PortoApplicationService.Filtro;
import com.eip.modules.logistics.application.PortoApplicationService.Kpis;
import com.eip.modules.logistics.application.PortoApplicationService.PortoAvaliado;
import com.eip.modules.logistics.domain.model.LogisticsContract.CongestionLevel;
import com.eip.modules.logistics.domain.port.out.PortoConsultaPort.PortoLinha;
import com.eip.modules.logistics.domain.port.out.PortoPdfPort.Kpi;
import com.eip.modules.logistics.domain.port.out.PortoPdfPort.Linha;

class PortoRelatorioServiceTest {

    private static PortoLinha porto(String name, Long capacidade) {
        return new PortoLinha(UUID.randomUUID(), "BRSSZ", name, "BRSSZ", "BR", "Santos", null, null, "MARÍTIMO",
                "SPA", capacidade, "OPERACIONAL", null, null, null, null, null, null, 0, 0, null);
    }

    @Test
    void linhaComValoresFormatadosEIndicadoresPreenchidos() {
        PortoAvaliado a = new PortoAvaliado(porto("Santos", 1234567L), Indicador.de(82),
                Indicador.de(CongestionLevel.HIGH), Map.of());

        List<Linha> linhas = PortoRelatorioService.linhas(List.of(a));

        assertThat(linhas).containsExactly(new Linha("Santos", "BRSSZ", "BR", "Santos", "MARÍTIMO", "SPA",
                "1.234.567", "OPERACIONAL", "82", "HIGH"));
    }

    @Test
    void indicadoresSemDadosAparecemComoSemDados() {
        PortoAvaliado a = new PortoAvaliado(porto("Itajaí", null), Indicador.semDados("x"),
                Indicador.semDados("y"), Map.of());

        Linha l = PortoRelatorioService.linhas(List.of(a)).get(0);

        assertThat(l.score()).isEqualTo("Sem dados");
        assertThat(l.congestionamento()).isEqualTo("Sem dados");
        assertThat(l.capacidadeAnual()).isEmpty();
    }

    @Test
    void kpisDoConjuntoComScoreMedioSemDados() {
        List<Kpi> kpis = PortoRelatorioService.kpis(new Kpis(3, 2, 1, Indicador.semDados("z"), 7));

        assertThat(kpis).containsExactly(
                new Kpi("Total de portos", "3"),
                new Kpi("Portos operacionais", "2"),
                new Kpi("Portos congestionados", "1"),
                new Kpi("Score logístico médio", "Sem dados"),
                new Kpi("Embarques ativos", "7"));
    }

    @Test
    void descricaoDosFiltros() {
        assertThat(PortoRelatorioService.descrever(new Filtro(null, " ", null, null, null))).isEqualTo("Nenhum");
        assertThat(PortoRelatorioService.descrever(new Filtro("san", "BR", null, "OPERACIONAL", CongestionLevel.LOW)))
                .isEqualTo("q=san, country=BR, operationalStatus=OPERACIONAL, congestionLevel=LOW");
    }
}
