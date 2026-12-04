package com.eip.modules.logistics.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.eip.modules.logistics.api.IndicadoresListaEmbarquesService;
import com.eip.modules.logistics.api.MotorIndicadoresService;
import com.eip.modules.logistics.application.TransportadoraApplicationService.Filtro;
import com.eip.modules.logistics.application.TransportadoraApplicationService.Kpis;
import com.eip.modules.logistics.application.TransportadoraApplicationService.TransportadoraAvaliada;
import com.eip.modules.logistics.application.TransportadoraApplicationService.Detalhe;
import com.eip.modules.logistics.domain.model.ShipmentStatus;
import com.eip.modules.logistics.domain.port.out.TransportadoraConsultaPort.CadastroLinha;
import com.eip.modules.logistics.domain.port.out.TransportadoraConsultaPort.EmbarqueLigadoLinha;
import com.eip.modules.logistics.domain.port.out.TransportadoraConsultaPort.EntregaLinha;
import com.eip.modules.logistics.domain.port.out.TransportadoraConsultaPort.TransportadoraLinha;

class TransportadoraApplicationServiceTest {

    private static final LocalDate D = LocalDate.of(2025, 5, 10);
    private static final UUID ALFA = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final UUID BETA = UUID.fromString("00000000-0000-0000-0000-00000000000b");
    private static final UUID CARGO = UUID.fromString("00000000-0000-0000-0000-00000000000c");

    private final MotorIndicadoresService motor = new MotorIndicadoresService();

    private static EntregaLinha ent(UUID t, LocalDate eta, LocalDate ata, String qtd, String unit,
                                    String frete, String moeda) {
        return new EntregaLinha(UUID.randomUUID(), t, eta, ata, new BigDecimal(qtd), unit,
                new BigDecimal(frete), moeda);
    }

    private List<TransportadoraAvaliada> cenario() {
        List<TransportadoraLinha> ts = List.of(
                new TransportadoraLinha(CARGO, "Cargo Log", null, "11222333000181", "AÉREO", "BR", "PR", null, "ATIVA"),
                new TransportadoraLinha(BETA, "Beta Navegação", "Beta", "33000167000101", "MARÍTIMO", "BR", "RJ", null, "INATIVA"),
                new TransportadoraLinha(ALFA, "Alfa Transportes", "Alfa", "12345678000195", "RODOVIÁRIO", "BR", "SP", null, "ATIVA"));
        List<EntregaLinha> es = List.of(
                ent(ALFA, D, D, "10", "MT", "1000", "BRL"),
                ent(ALFA, D, D.plusDays(2), "10000", "KG", "3000", null),
                // frete em USD fica fora do custo (sem PTAX)
                ent(ALFA, null, null, "10", "MT", "5000", "USD"),
                ent(BETA, D, D, "5", "TON", "500", "BRL"));
        return TransportadoraApplicationService.avaliar(ts, es, motor);
    }

    private static TransportadoraAvaliada de(List<TransportadoraAvaliada> l, UUID id) {
        return l.stream().filter(a -> a.linha().id().equals(id)).findFirst().orElseThrow();
    }

    @Test
    void indicadoresPorTransportadora() {
        List<TransportadoraAvaliada> l = cenario();
        TransportadoraAvaliada alfa = de(l, ALFA);
        assertThat(alfa.totalEntregas()).isEqualTo(3);
        assertThat(alfa.sla().valor()).isEqualByComparingTo("50.00");
        assertThat(alfa.custoPorTonelada().valor()).isEqualByComparingTo("200.00");
        // referencia = (200 + 100) / 2 = 150 -> custo 0,75; (60 x 0,5 + 40 x 0,75) = 60
        assertThat(alfa.score().valor()).isEqualTo(60);
        assertThat(de(l, BETA).score().valor()).isEqualTo(100);

        TransportadoraAvaliada cargo = de(l, CARGO);
        assertThat(cargo.totalEntregas()).isZero();
        assertThat(cargo.score().semDados()).isTrue();
        assertThat(cargo.sla().motivo()).isEqualTo("Transportadora sem embarques entregues");
        assertThat(cargo.custoPorTonelada().semDados()).isTrue();
    }

    @Test
    void kpisIgnoramTransportadorasSemEntregas() {
        Kpis k = TransportadoraApplicationService.kpis(cenario());
        assertThat(k.totalTransportadoras()).isEqualTo(3);
        assertThat(k.ativas()).isEqualTo(2);
        assertThat(k.transportadorasComEntregas()).isEqualTo(2);
        assertThat(k.scoreMedio().valor()).isEqualTo(80);
        assertThat(k.slaMedio().valor()).isEqualByComparingTo("75.00");
        assertThat(k.custoMedioPorTonelada().valor()).isEqualByComparingTo("150.00");
    }

    @Test
    void kpisSemDadosSemNenhumaEntrega() {
        Kpis k = TransportadoraApplicationService.kpis(List.of(de(cenario(), CARGO)));
        assertThat(k.transportadorasComEntregas()).isZero();
        assertThat(k.scoreMedio().semDados()).isTrue();
        assertThat(k.slaMedio().semDados()).isTrue();
        assertThat(k.custoMedioPorTonelada().semDados()).isTrue();
    }

    @Test
    void filtrosEmELogicoEOrdemPorRazaoSocial() {
        List<TransportadoraAvaliada> l = cenario();
        assertThat(ids(TransportadoraApplicationService.filtrarEOrdenar(l, null)))
                .containsExactly(ALFA, BETA, CARGO);
        assertThat(ids(filtrar(l, new Filtro("12.345.678/0001-95", null, null, null, null, null))))
                .containsExactly(ALFA);
        assertThat(ids(filtrar(l, new Filtro("12345678", null, null, null, null, null)))).containsExactly(ALFA);
        assertThat(ids(filtrar(l, new Filtro("navegacao", null, null, null, null, null)))).containsExactly(BETA);
        assertThat(ids(filtrar(l, new Filtro(null, "rodoviário", "ativa", "sp", null, null)))).containsExactly(ALFA);
        assertThat(ids(filtrar(l, new Filtro(null, "MARÍTIMO", "ATIVA", null, null, null)))).isEmpty();
        // sem score / sem custo ficam fora quando o filtro e informado
        assertThat(ids(filtrar(l, new Filtro(null, null, null, null, 70, null)))).containsExactly(BETA);
        assertThat(ids(filtrar(l, new Filtro(null, null, null, null, null, new BigDecimal("150")))))
                .containsExactly(BETA);
    }

    @Test
    void cnpjSoCasaComBuscaNumerica() {
        assertThat(TransportadoraApplicationService.correspondeCnpj("12345678000195", "12.345.678/0001-95")).isTrue();
        assertThat(TransportadoraApplicationService.correspondeCnpj("12345678000195", "Transp 1")).isFalse();
    }

    private static List<TransportadoraAvaliada> filtrar(List<TransportadoraAvaliada> l, Filtro f) {
        return TransportadoraApplicationService.filtrarEOrdenar(l, f);
    }

    private static List<UUID> ids(List<TransportadoraAvaliada> l) {
        return l.stream().map(a -> a.linha().id()).toList();
    }

    // ---------------------------------------------------------------- detalhe

    private static CadastroLinha cadastro(UUID id, String status) {
        return new CadastroLinha(id, "Alfa Transportes", "Alfa", "12345678000195", "RODOVIÁRIO", "BR", "SP",
                "Santos", null, null, null, null, null, status, Instant.EPOCH, Instant.EPOCH, 3L);
    }

    private static EmbarqueLigadoLinha emb(String num, String origem, String destino, ShipmentStatus st,
                                           LocalDate etd, LocalDate eta, LocalDate ata, String frete, long updated) {
        return new EmbarqueLigadoLinha(UUID.randomUUID(), num, origem, "BR", null, destino, "CN", null, null,
                "MARÍTIMO", BigDecimal.TEN, "MT", etd, eta, ata, st, 5, null,
                frete == null ? null : new BigDecimal(frete), "BRL", Instant.ofEpochSecond(updated));
    }

    private Detalhe detalhe(UUID id, String status, List<EmbarqueLigadoLinha> embs) {
        TransportadoraAvaliada av = de(cenario(), id);
        return TransportadoraApplicationService.montarDetalhe(cadastro(id, status), av,
                TransportadoraApplicationService.referenciaCusto(cenario()), embs, null, Map.of(),
                new IndicadoresListaEmbarquesService(motor), D.plusDays(30));
    }

    @Test
    void detalheDerivaCoberturaRotasEDesempenho() {
        List<EmbarqueLigadoLinha> embs = List.of(
                emb("E1", "Santos", "Xangai", ShipmentStatus.ENTREGUE, D.minusDays(20), D, D.plusDays(2), "1000", 10),
                emb("E2", "Santos", "Xangai", ShipmentStatus.ENTREGUE, D.minusDays(10), D, D, "3000", 20),
                emb("E3", "Paranaguá", "Roterdã", ShipmentStatus.PLANEJADO, null, D.plusDays(60), null, null, 30));
        Detalhe d = detalhe(ALFA, "ATIVA", embs);

        assertThat(d.totalEmbarques()).isEqualTo(3);
        assertThat(d.embarques().get(0).linha().shipmentNumber()).isEqualTo("E3");
        assertThat(d.cobertura().modais()).containsExactly("MARÍTIMO");
        assertThat(d.cobertura().portos()).containsExactly("Paranaguá", "Roterdã", "Santos", "Xangai");
        assertThat(d.cobertura().paises()).containsExactly("BR", "CN");
        assertThat(d.cobertura().rotas().get(0).origem()).isEqualTo("Santos");
        assertThat(d.cobertura().rotas().get(0).shipmentCount()).isEqualTo(2);
        assertThat(d.cobertura().rotas().get(0).tempoMedioDias().valor()).isEqualByComparingTo("16.00");
        assertThat(d.cobertura().rotas().get(0).custoMedioFrete().valor()).isEqualByComparingTo("2000.00");
        assertThat(d.cobertura().rotas().get(1).tempoMedioDias().semDados()).isTrue();
        assertThat(d.desempenho().totalEntregas()).isEqualTo(3);
        assertThat(d.desempenho().sla()).isEqualTo(d.desempenho().pontualidade());
        assertThat(d.desempenho().tempoMedioEntregaDias().valor()).isEqualByComparingTo("16.00");
        // E1 entregue com ATA 2 dias apos a ETA
        assertThat(d.embarques().stream().filter(e -> e.linha().shipmentNumber().equals("E1")).findFirst()
                .orElseThrow().diasAtraso()).isEqualTo(2);
    }

    @Test
    void detalheLimitaA50EmbarquesEA10Rotas() {
        List<EmbarqueLigadoLinha> embs = new java.util.ArrayList<>();
        for (int i = 0; i < 60; i++) {
            embs.add(emb("E" + i, "O" + i, "D" + i, ShipmentStatus.PLANEJADO, null, D.plusDays(90), null, null, i));
        }
        Detalhe d = detalhe(ALFA, "ATIVA", embs);
        assertThat(d.embarques()).hasSize(50);
        assertThat(d.totalEmbarques()).isEqualTo(60);
        assertThat(d.embarques().get(0).linha().shipmentNumber()).isEqualTo("E59");
        assertThat(d.cobertura().rotas()).hasSize(10);
    }

    @Test
    void detalheSemHistoricoTemSemDadosEAlertasDeterministicos() {
        Detalhe d = detalhe(CARGO, "SUSPENSA", List.of());
        assertThat(d.score().semDados()).isTrue();
        assertThat(d.desempenho().tempoMedioEntregaDias().motivo()).isEqualTo("Transportadora sem embarques entregues");
        assertThat(d.alertas()).extracting(a -> a.codigo()).containsExactly("SEM_ENTREGAS", "STATUS_SUSPENSA");
        assertThat(d.alertas().get(1).severidade()).isEqualTo("HIGH");
        assertThat(d.cobertura().rotas()).isEmpty();
    }

    @Test
    void alertasSlaBaixoECustoAcimaDaReferencia() {
        // ALFA: SLA 50 (< 60 -> HIGH), custo 200 > 1,2 x 150
        Detalhe d = detalhe(ALFA, "INATIVA", List.of());
        assertThat(d.alertas()).extracting(a -> a.codigo())
                .containsExactly("SLA_BAIXO", "CUSTO_ACIMA_REFERENCIA", "STATUS_INATIVA");
        assertThat(d.alertas().get(0).severidade()).isEqualTo("HIGH");
        assertThat(d.alertas().get(0).mensagem()).contains("50.00");
        assertThat(d.alertas().get(1).severidade()).isEqualTo("MEDIUM");
    }
}