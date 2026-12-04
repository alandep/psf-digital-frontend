package com.eip.modules.logistics.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.eip.modules.logistics.api.MotorIndicadoresService;
import com.eip.modules.logistics.application.PortoApplicationService.Indicadores;
import com.eip.modules.logistics.application.PortoApplicationService.Rota;
import com.eip.modules.logistics.domain.model.LogisticsContract.CongestionLevel;
import com.eip.modules.logistics.domain.model.ShipmentStatus;
import com.eip.modules.logistics.domain.port.out.PortoConsultaPort.EmbarqueDoPortoLinha;
import com.eip.modules.logistics.domain.port.out.PortoConsultaPort.PortoCadastro;
import com.eip.modules.logistics.domain.port.out.PortoConsultaPort.PortoLinha;

class PortoDetalheCalculoTest {

    private static final LocalDate HOJE = LocalDate.of(2025, 6, 1);
    private static final UUID SANTOS = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID ROTTERDAM = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private final MotorIndicadoresService motor = new MotorIndicadoresService();

    private static PortoCadastro cadastro(Integer capacidade) {
        PortoLinha l = new PortoLinha(SANTOS, "BRSSZ", "Santos", "BRSSZ", "BR", null, null, null, null, null,
                null, null, null, null, null, null, null, capacidade, 0, 0, null);
        return new PortoCadastro(l, null, null, List.of(), List.of(), List.of(), 0);
    }

    private static EmbarqueDoPortoLinha emb(UUID origem, UUID destino, ShipmentStatus s, LocalDate etd,
                                            LocalDate eta, LocalDate ata, BigDecimal frete, String moeda) {
        return new EmbarqueDoPortoLinha(UUID.randomUUID(), "S", null, null, List.of(), origem, "Origem", destino,
                "Destino", null, null, s, etd, eta, ata, frete, null, null, moeda, null, null, null, null, null,
                null);
    }

    @Test
    void esperaMediaIgnoraAdiantamentoEUsaSoEntreguesComDestinoNoPorto() {
        LocalDate eta = LocalDate.of(2025, 5, 1);
        List<EmbarqueDoPortoLinha> es = List.of(
                emb(ROTTERDAM, SANTOS, ShipmentStatus.ENTREGUE, null, eta, eta.plusDays(4), null, null),
                emb(ROTTERDAM, SANTOS, ShipmentStatus.ENTREGUE, null, eta, eta.minusDays(3), null, null),
                emb(SANTOS, ROTTERDAM, ShipmentStatus.ENTREGUE, null, eta, eta.plusDays(9), null, null));
        Indicadores i = PortoApplicationService.calcularIndicadores(cadastro(null), es, motor, HOJE, Instant.EPOCH);
        assertThat(i.avgWaitTime().valor()).isEqualByComparingTo("2.00");
        assertThat(i.sampleSize()).isEqualTo(3);
        assertThat(i.avgBerthingTime().semDados()).isTrue();
        assertThat(i.avgClearanceTime().semDados()).isTrue();
        assertThat(i.currentOccupancy().semDados()).isTrue();
        assertThat(i.congestionLevel().semDados()).isTrue();
    }

    @Test
    void ocupacaoECongestionamentoUsamAtivosSobreCapacidade() {
        List<EmbarqueDoPortoLinha> es = new ArrayList<>();
        for (int k = 0; k < 3; k++) {
            es.add(emb(SANTOS, ROTTERDAM, ShipmentStatus.EM_TRANSITO, null, null, null, null, null));
        }
        es.add(emb(SANTOS, ROTTERDAM, ShipmentStatus.CANCELADO, null, null, null, null, null));
        Indicadores i = PortoApplicationService.calcularIndicadores(cadastro(4), es, motor, HOJE, Instant.EPOCH);
        assertThat(i.currentOccupancy().valor()).isEqualTo(0.75);
        assertThat(i.congestionLevel().valor()).isEqualTo(CongestionLevel.HIGH);
    }

    @Test
    void movimentoDiarioContaEtdNaOrigemEAtaNoDestinoNosUltimos30Dias() {
        List<EmbarqueDoPortoLinha> es = List.of(
                emb(SANTOS, ROTTERDAM, ShipmentStatus.EM_TRANSITO, HOJE.minusDays(10), null, null, null, null),
                emb(ROTTERDAM, SANTOS, ShipmentStatus.ENTREGUE, null, null, HOJE.minusDays(5), null, null),
                emb(SANTOS, ROTTERDAM, ShipmentStatus.ENTREGUE, HOJE.minusDays(40), null, null, null, null));
        Indicadores i = PortoApplicationService.calcularIndicadores(cadastro(null), es, motor, HOJE, Instant.EPOCH);
        assertThat(i.dailyMovement().valor()).isEqualByComparingTo("0.07");
    }

    @Test
    void semEmbarquesTudoSemDados() {
        Indicadores i = PortoApplicationService.calcularIndicadores(cadastro(null), List.of(), motor, HOJE, Instant.EPOCH);
        assertThat(i.avgWaitTime().semDados()).isTrue();
        assertThat(i.dailyMovement().semDados()).isTrue();
        assertThat(i.sampleSize()).isZero();
        assertThat(PortoApplicationService.calcularRotas(SANTOS, List.of())).isEmpty();
    }

    @Test
    void rotasAgrupamPorOrigemEDestinoComTempoECustoEmBrl() {
        LocalDate etd = LocalDate.of(2025, 5, 1);
        List<EmbarqueDoPortoLinha> es = List.of(
                emb(SANTOS, ROTTERDAM, ShipmentStatus.ENTREGUE, etd, null, etd.plusDays(20), new BigDecimal("100"), "BRL"),
                emb(SANTOS, ROTTERDAM, ShipmentStatus.ENTREGUE, etd, null, etd.plusDays(30), new BigDecimal("200"), null),
                emb(SANTOS, ROTTERDAM, ShipmentStatus.ENTREGUE, etd, null, etd.plusDays(25), new BigDecimal("900"), "USD"),
                emb(SANTOS, ROTTERDAM, ShipmentStatus.EM_TRANSITO, etd, null, null, null, null),
                emb(ROTTERDAM, SANTOS, ShipmentStatus.EM_TRANSITO, etd, null, null, null, null),
                emb(SANTOS, null, ShipmentStatus.PLANEJADO, null, null, null, null, null));
        List<Rota> rotas = PortoApplicationService.calcularRotas(SANTOS, es);
        assertThat(rotas).hasSize(2);
        Rota r = rotas.get(0);
        assertThat(r.shipmentCount()).isEqualTo(4);
        assertThat(r.avgTime().valor()).isEqualByComparingTo("25.00");
        assertThat(r.avgCost().valor()).isEqualByComparingTo("150.00");
        Rota semHistorico = rotas.get(1);
        assertThat(semHistorico.avgTime().semDados()).isTrue();
        assertThat(semHistorico.avgCost().semDados()).isTrue();
    }

    @Test
    void entreguesRecentesLimitadosA20PorAtaDecrescente() {
        List<EmbarqueDoPortoLinha> es = new ArrayList<>();
        for (int k = 0; k < 25; k++) {
            es.add(emb(SANTOS, ROTTERDAM, ShipmentStatus.ENTREGUE, null, null, HOJE.minusDays(k), null, null));
        }
        es.add(emb(SANTOS, ROTTERDAM, ShipmentStatus.EM_TRANSITO, null, null, null, null, null));
        List<EmbarqueDoPortoLinha> r = PortoApplicationService.selecionarEntreguesRecentes(es);
        assertThat(r).hasSize(20);
        assertThat(r.get(0).ata()).isEqualTo(HOJE);
        assertThat(r.get(19).ata()).isEqualTo(HOJE.minusDays(19));
        assertThat(PortoApplicationService.selecionarAtivos(es, motor)).hasSize(1);
    }
}
