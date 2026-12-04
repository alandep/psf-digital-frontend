package com.eip.modules.logistics.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.eip.modules.logistics.api.MotorIndicadoresService;
import com.eip.modules.logistics.application.PortoApplicationService.Filtro;
import com.eip.modules.logistics.application.PortoApplicationService.Kpis;
import com.eip.modules.logistics.application.PortoApplicationService.PortoAvaliado;
import com.eip.modules.logistics.domain.model.LogisticsContract.CongestionLevel;
import com.eip.modules.logistics.domain.model.ShipmentStatus;
import com.eip.modules.logistics.domain.port.out.PortoConsultaPort.EmbarquePortoLinha;
import com.eip.modules.logistics.domain.port.out.PortoConsultaPort.PortoLinha;

class PortoApplicationServiceTest {

    private static final LocalDate HOJE = LocalDate.of(2025, 6, 1);
    private final MotorIndicadoresService motor = new MotorIndicadoresService();

    private static final UUID SANTOS = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID PARANAGUA = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private static final UUID ITAJAI = UUID.fromString("00000000-0000-0000-0000-000000000003");

    private static PortoLinha porto(UUID id, String name, String code, String country, String type,
                                    String status, Integer capacidade) {
        return new PortoLinha(id, code, name, code, country, null, null, null, type, null, null,
                status, null, null, null, null, null, capacidade, 0, 0, null);
    }

    private static EmbarquePortoLinha emb(UUID origem, UUID destino, UUID transbordo, ShipmentStatus s,
                                          LocalDate eta, LocalDate ata) {
        return new EmbarquePortoLinha(UUID.randomUUID(), origem, destino, transbordo, s, eta, ata);
    }

    private List<PortoAvaliado> cenario() {
        List<PortoLinha> portos = List.of(
                porto(SANTOS, "Santos", "BRSSZ", "BR", "MARÍTIMO", "OPERACIONAL", 4),
                porto(PARANAGUA, "Paranaguá", "BRPNG", "BR", "MARÍTIMO", "CONGESTIONADO", 10),
                porto(ITAJAI, "Itajaí", "BRITJ", "BR", "FLUVIAL", "OPERACIONAL", null));
        LocalDate eta = LocalDate.of(2025, 5, 10);
        List<EmbarquePortoLinha> embarques = List.of(
                // 3 ativos em Santos (um deles tambem passa por Paranagua como transbordo)
                emb(SANTOS, ITAJAI, PARANAGUA, ShipmentStatus.EM_TRANSITO, null, null),
                emb(SANTOS, null, null, ShipmentStatus.PLANEJADO, null, null),
                emb(SANTOS, SANTOS, null, ShipmentStatus.PLANEJADO, null, null),
                emb(SANTOS, null, null, ShipmentStatus.CANCELADO, null, null),
                // historico entregue com destino Santos: um atrasado 4 dias e um no prazo
                emb(PARANAGUA, SANTOS, null, ShipmentStatus.ENTREGUE, eta, eta.plusDays(4)),
                emb(PARANAGUA, SANTOS, null, ShipmentStatus.ENTREGUE, eta, eta));
        return PortoApplicationService.avaliar(portos, embarques, motor, HOJE);
    }

    private static PortoAvaliado de(List<PortoAvaliado> l, UUID id) {
        return l.stream().filter(a -> a.linha().id().equals(id)).findFirst().orElseThrow();
    }

    @Test
    void derivaCongestionamentoEScorePeloMotor() {
        List<PortoAvaliado> l = cenario();
        PortoAvaliado santos = de(l, SANTOS);
        // 3 ativos / capacidade 4 = 0.75 -> HIGH (limite pertence a faixa superior)
        assertThat(santos.congestionLevel().valor()).isEqualTo(CongestionLevel.HIGH);
        assertThat(santos.embarquesAtivos()).hasSize(3);
        assertThat(santos.logisticsScore().semDados()).isFalse();
        // Paranagua: 1 ativo / 10 -> LOW; tem historico (2 entregues como origem)
        assertThat(de(l, PARANAGUA).congestionLevel().valor()).isEqualTo(CongestionLevel.LOW);
        assertThat(de(l, PARANAGUA).logisticsScore().semDados()).isFalse();
    }

    @Test
    void semCapacidadeOuSemHistoricoEhSemDados() {
        PortoAvaliado itajai = de(cenario(), ITAJAI);
        assertThat(itajai.congestionLevel().semDados()).isTrue();
        assertThat(itajai.congestionLevel().motivo()).isEqualTo("Capacidade não informada no cadastro do porto");
        assertThat(itajai.logisticsScore().semDados()).isTrue();
        assertThat(itajai.logisticsScore().motivo()).isEqualTo("Sem embarques históricos no porto");
    }

    @Test
    void filtrosEmELogicoSemCaixaESemAcento() {
        List<PortoAvaliado> l = cenario();
        assertThat(PortoApplicationService.filtrarEOrdenar(l, new Filtro("paranagua", null, null, null, null)))
                .extracting(a -> a.linha().id()).containsExactly(PARANAGUA);
        assertThat(PortoApplicationService.filtrarEOrdenar(l, new Filtro("brssz", null, null, null, null)))
                .extracting(a -> a.linha().id()).containsExactly(SANTOS);
        assertThat(PortoApplicationService.filtrarEOrdenar(l,
                new Filtro(null, "br", "MARITIMO", "operacional", null)))
                .extracting(a -> a.linha().id()).containsExactly(SANTOS);
        assertThat(PortoApplicationService.filtrarEOrdenar(l,
                new Filtro(null, null, null, null, CongestionLevel.HIGH)))
                .extracting(a -> a.linha().id()).containsExactly(SANTOS);
        // ordem por nome: Itajai, Paranagua, Santos
        assertThat(PortoApplicationService.filtrarEOrdenar(l, null))
                .extracting(a -> a.linha().id()).containsExactly(ITAJAI, PARANAGUA, SANTOS);
    }

    @Test
    void kpisContamEmbarquesAtivosDistintosEMediaDoScore() {
        List<PortoAvaliado> l = cenario();
        Kpis k = PortoApplicationService.kpis(l, motor);
        assertThat(k.totalPortos()).isEqualTo(3);
        assertThat(k.portosOperacionais()).isEqualTo(2);
        assertThat(k.portosCongestionados()).isEqualTo(1);
        // o embarque em transito passa por Santos, Itajai e Paranagua mas conta uma vez
        assertThat(k.embarquesAtivos()).isEqualTo(3);
        int s1 = de(l, SANTOS).logisticsScore().valor();
        int s2 = de(l, PARANAGUA).logisticsScore().valor();
        assertThat(k.scoreLogisticoMedio().valor()).isEqualTo((int) Math.round((s1 + s2) / 2.0));

        Kpis vazio = PortoApplicationService.kpis(List.of(de(l, ITAJAI)), motor);
        assertThat(vazio.scoreLogisticoMedio().semDados()).isTrue();
        assertThat(vazio.embarquesAtivos()).isEqualTo(1);
    }

    @Test
    void completudeContaOsDezesseisCampos() {
        PortoLinha completo = new PortoLinha(SANTOS, "BRSSZ", "Santos", "BRSSZ", "BR", "Santos",
                BigDecimal.ONE, BigDecimal.ONE, "MARÍTIMO", "SPA", 1L, "OPERACIONAL", "24h",
                10, BigDecimal.TEN, 5L, 3, 4, 2, 1, null);
        assertThat(PortoApplicationService.completude(completo)).isEqualTo(1.0);
        assertThat(PortoApplicationService.completude(porto(SANTOS, "S", "X", "BR", null, null, null)))
                .isEqualTo(1.0 / 16);
    }
}
