package com.eip.modules.logistics.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionOperations;

import com.eip.modules.ai.application.AiQuotaExceededException;
import com.eip.modules.logistics.ai.LogisticsAiService;
import com.eip.modules.logistics.ai.LogisticsAiService.Insight;
import com.eip.modules.logistics.ai.LogisticsInsightKind;
import com.eip.modules.logistics.api.MotorIndicadoresService;
import com.eip.modules.logistics.application.TransportadoraSimulacaoService.Pedido;
import com.eip.modules.logistics.application.TransportadoraSimulacaoService.Resultado;
import com.eip.modules.logistics.domain.model.LogisticsException;
import com.eip.modules.logistics.domain.port.out.TransportadoraSimulacaoPort;

class TransportadoraSimulacaoServiceTest {

    private static final UUID ORG = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID SANTOS = UUID.fromString("00000000-0000-0000-0000-0000000000a1");
    private static final UUID ROTTERDAM = UUID.fromString("00000000-0000-0000-0000-0000000000a2");
    private static final UUID PRODUTO = UUID.fromString("00000000-0000-0000-0000-0000000000b1");
    private static final UUID ALFA = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final UUID BETA = UUID.fromString("00000000-0000-0000-0000-00000000000b");
    private static final LocalDate HOJE = LocalDate.of(2025, 6, 10);
    private static final LocalDate ETD = LocalDate.of(2025, 1, 1);

    /** Porta falsa em memoria. */
    private static final class PortaFalsa implements TransportadoraSimulacaoPort {
        final List<EntregaRotaLinha> entregas = new ArrayList<>();
        int consultas;

        @Override
        public boolean portoDoTenant(UUID org, UUID portoId) {
            return org.equals(ORG) && (SANTOS.equals(portoId) || ROTTERDAM.equals(portoId));
        }

        @Override
        public boolean produtoDoTenant(UUID org, UUID produtoId) {
            return org.equals(ORG) && PRODUTO.equals(produtoId);
        }

        @Override
        public List<EntregaRotaLinha> entregasDaRota(UUID org, UUID origem, UUID destino, String modal) {
            consultas++;
            return entregas;
        }
    }

    private final PortaFalsa porta = new PortaFalsa();
    private final LogisticsAiService ai = mock(LogisticsAiService.class);
    private final TransportadoraSimulacaoService service = new TransportadoraSimulacaoService(
            porta, new MotorIndicadoresService(), ai, TransactionOperations.withoutTransaction());

    private static Pedido pedido() {
        return new Pedido(SANTOS.toString(), ROTTERDAM.toString(), PRODUTO.toString(), new BigDecimal("100"),
                "marítimo", "FOB", HOJE.plusDays(5));
    }

    /** {@code n} entregas; as {@code noPrazo} primeiras com ATA = ETA, as demais com 2 dias de atraso. */
    private void entregas(UUID id, String nome, String status, int n, int noPrazo, String frete, int dias) {
        for (int i = 0; i < n; i++) {
            LocalDate ata = ETD.plusDays(dias);
            LocalDate eta = i < noPrazo ? ata : ata.minusDays(2);
            porta.entregas.add(new TransportadoraSimulacaoPort.EntregaRotaLinha(
                    id, nome, status, ETD, eta, ata, new BigDecimal("10"), "MT", new BigDecimal(frete), "BRL"));
        }
    }

    private static Insight insight() {
        return new Insight("Alfa lidera o ranking", List.of("Priorizar a Alfa"), "modelo-x",
                OffsetDateTime.now(), false, 0);
    }

    @Test
    void rankingCustoTempoEEtaDaMelhorTransportadora() {
        // Alfa: 100% no prazo, 10 t por entrega e frete 1000 => 100 BRL/t, 30 dias. Beta: 60% no prazo.
        entregas(ALFA, "Alfa", "ATIVA", 5, 5, "1000", 30);
        entregas(BETA, "Beta", "ATIVA", 5, 3, "500", 20);
        when(ai.explain(eq(ORG), eq(LogisticsInsightKind.TRANSPORTADORA), any())).thenReturn(insight());

        Resultado r = service.simular(ORG, pedido(), HOJE);

        assertThat(r.semDados()).isFalse();
        assertThat(r.bestCarrierId()).isEqualTo(ALFA.toString());
        assertThat(r.bestCarrier()).isEqualTo("Alfa");
        assertThat(r.ranking()).extracting(i -> i.posicao()).containsExactly(1, 2);
        assertThat(r.ranking().get(0).sla()).isEqualByComparingTo("100.00");
        assertThat(r.ranking().get(1).sla()).isEqualByComparingTo("60.00");
        assertThat(r.estimatedCost().valor()).isEqualByComparingTo("10000.00");
        assertThat(r.estimatedTime().valor()).isEqualByComparingTo("30.00");
        assertThat(r.eta()).isEqualTo(HOJE.plusDays(5 + 30));
        assertThat(r.availability()).isNull();
        assertThat(r.sampleSize()).isEqualTo(5);
        assertThat(r.aiExplanation()).contains("Alfa lidera o ranking").contains("Priorizar a Alfa");
        assertThat(r.aiUnavailableReason()).isNull();
    }

    @Test
    void falhaDaIaFicaEmAiUnavailableReasonComRankingIntacto() {
        entregas(ALFA, "Alfa", "ATIVA", 5, 5, "1000", 30);
        when(ai.explain(any(), any(), any())).thenThrow(new AiQuotaExceededException("sem franquia"));

        Resultado r = service.simular(ORG, pedido(), HOJE);

        assertThat(r.semDados()).isFalse();
        assertThat(r.ranking()).hasSize(1);
        assertThat(r.estimatedCost().valor()).isEqualByComparingTo("10000.00");
        assertThat(r.aiExplanation()).isNull();
        assertThat(r.aiUnavailableReason()).isEqualTo("Franquia de IA esgotada");
    }

    @Test
    void indisponibilidadeGenericaDaIaTambemECapturada() {
        entregas(ALFA, "Alfa", "ATIVA", 5, 5, "1000", 30);
        when(ai.explain(any(), any(), any())).thenThrow(new IllegalStateException("fora do ar"));

        Resultado r = service.simular(ORG, pedido(), HOJE);

        assertThat(r.ranking()).hasSize(1);
        assertThat(r.aiUnavailableReason()).isEqualTo("IA indisponível no momento");
    }

    @Test
    void amostraInsuficienteOuTransportadoraInativaResultaEmSemDadosSemChamarIa() {
        entregas(ALFA, "Alfa", "ATIVA", 4, 4, "1000", 30);
        entregas(BETA, "Beta", "INATIVA", 8, 8, "500", 20);

        Resultado r = service.simular(ORG, pedido(), HOJE);

        assertThat(r.semDados()).isTrue();
        assertThat(r.motivo()).isEqualTo("Histórico insuficiente para simular este transporte");
        assertThat(r.ranking()).isEmpty();
        assertThat(r.bestCarrierId()).isNull();
        assertThat(r.estimatedCost()).isNull();
        assertThat(r.aiExplanation()).isNull();
        verify(ai, never()).explain(any(), any(), any());
    }

    @Test
    void semFreteOCustoEstimadoFicaSemDados() {
        for (int i = 0; i < 5; i++) {
            porta.entregas.add(new TransportadoraSimulacaoPort.EntregaRotaLinha(
                    ALFA, "Alfa", "ATIVA", ETD, ETD.plusDays(30), ETD.plusDays(30), new BigDecimal("10"), "MT",
                    null, null));
        }
        when(ai.explain(any(), any(), any())).thenReturn(insight());

        Resultado r = service.simular(ORG, pedido(), HOJE);

        assertThat(r.estimatedCost().semDados()).isTrue();
        assertThat(r.ranking().get(0).custoPorTonelada()).isNull();
        assertThat(r.estimatedTime().valor()).isEqualByComparingTo("30.00");
    }

    @Test
    void validacaoRetorna422ComOsCamposInvalidosSemConsultarHistorico() {
        Pedido ruim = new Pedido(UUID.randomUUID().toString(), "nao-uuid", UUID.randomUUID().toString(),
                BigDecimal.ZERO, "SUBMARINO", null, HOJE.minusDays(1));

        assertThatThrownBy(() -> service.simular(ORG, ruim, HOJE))
                .isInstanceOfSatisfying(LogisticsException.class, e -> {
                    assertThat(e.httpStatus()).isEqualTo(422);
                    assertThat(e.errors()).extracting(f -> f.field())
                            .containsExactlyInAnyOrder("origin", "destination", "product", "quantity", "modal",
                                    "desiredDate");
                });
        assertThat(porta.consultas).isZero();
        verify(ai, never()).explain(any(), any(), any());
    }

    @Test
    void dataDesejadaDeHojeEAceita() {
        Pedido p = new Pedido(SANTOS.toString(), ROTTERDAM.toString(), PRODUTO.toString(), BigDecimal.ONE,
                "MARÍTIMO", null, HOJE);
        assertThat(service.simular(ORG, p, HOJE).semDados()).isTrue();
        assertThat(porta.consultas).isEqualTo(1);
    }

    @Test
    void indicadoresEnviadosParaIaContemSomenteORankingCalculado() {
        entregas(ALFA, "Alfa", "ATIVA", 5, 5, "1000", 30);
        when(ai.explain(any(), any(), any())).thenReturn(insight());

        service.simular(ORG, pedido(), HOJE);

        @SuppressWarnings("unchecked")
        org.mockito.ArgumentCaptor<Map<String, Object>> cap = org.mockito.ArgumentCaptor.forClass(Map.class);
        verify(ai).explain(eq(ORG), eq(LogisticsInsightKind.TRANSPORTADORA), cap.capture());
        assertThat(cap.getValue()).containsKeys("ranking", "custoEstimado", "tempoEstimadoDias", "etaEstimada");
    }
}
