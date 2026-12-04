package com.eip.modules.logistics.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.eip.modules.logistics.ai.LogisticsAiService;
import com.eip.modules.logistics.ai.LogisticsInsightKind;
import com.eip.modules.logistics.api.IndicadoresListaEmbarquesService;
import com.eip.modules.logistics.api.MotorIndicadoresService;
import com.eip.modules.logistics.application.EmbarqueIaResumoService.Resultado;
import com.eip.modules.logistics.application.EmbarqueIaService.Previsao;
import com.eip.modules.logistics.domain.model.ShipmentStatus;
import com.eip.modules.logistics.domain.port.out.EmbarqueConsultaPort;
import com.eip.modules.logistics.domain.port.out.EmbarqueConsultaPort.EmbarqueLinha;
import com.eip.modules.logistics.domain.port.out.EmbarqueIaConsultaPort;
import com.eip.modules.logistics.domain.port.out.EmbarqueIaConsultaPort.EntregueRota;
import com.eip.platform.error.DomainException;
import com.eip.platform.tenant.OrganizationContext;
import com.eip.platform.tenant.OrganizationContextHolder;
import com.eip.platform.tenant.OrganizationId;

class EmbarqueIaServiceTest {

    private static final UUID ORG = UUID.fromString("00000000-0000-0000-0000-0000000000a1");
    private static final UUID USER = UUID.fromString("00000000-0000-0000-0000-0000000000b1");
    private static final UUID EMB = UUID.fromString("00000000-0000-0000-0000-0000000000c1");
    private static final UUID ORIGEM = UUID.fromString("00000000-0000-0000-0000-0000000000d1");
    private static final UUID DESTINO = UUID.fromString("00000000-0000-0000-0000-0000000000d2");
    private static final UUID T1 = UUID.fromString("00000000-0000-0000-0000-0000000000e1");

    private EmbarqueConsultaPort consulta;
    private EmbarqueIaConsultaPort historico;
    private EmbarqueIaService service;

    @BeforeEach
    void setUp() {
        OrganizationContextHolder.set(OrganizationContext.authenticated(OrganizationId.of(ORG), USER));
        consulta = mock(EmbarqueConsultaPort.class);
        historico = mock(EmbarqueIaConsultaPort.class);
        MotorIndicadoresService motor = new MotorIndicadoresService();
        service = new EmbarqueIaService(consulta, historico, new IndicadoresListaEmbarquesService(motor), motor);
        when(consulta.porId(eq(ORG), eq(EMB))).thenReturn(Optional.of(linha()));
        when(consulta.taxaAtrasoPorTransportadora(ORG)).thenReturn(Map.of());
        when(consulta.taxaAtrasoPorPortoDestino(ORG)).thenReturn(Map.of());
    }

    @AfterEach
    void tearDown() {
        OrganizationContextHolder.clear();
    }

    @Test
    void amostraQuatroDevolveSemDados() {
        when(historico.entreguesDaRota(ORG, ORIGEM, DESTINO)).thenReturn(entregues(4));

        Previsao p = service.obter(EMB);

        assertThat(p.semDados()).isTrue();
        assertThat(p.motivo()).isEqualTo("Hist\u00f3rico insuficiente");
        assertThat(p.etaPredito()).isNull();
        assertThat(p.economiaEstimada()).isNull();
        assertThat(p.portoSugerido()).isNull();
        assertThat(p.melhorTransportadora()).isNull();
        assertThat(p.sugestaoRota()).isNull();
        assertThat(p.tamanhoAmostra()).isEqualTo(4);
    }

    @Test
    void amostraCincoDevolveValores() {
        // custos 100,100,100,100,200 (media 120), tempo 10 dias, todos no prazo, mesma rota
        List<EntregueRota> lista = new ArrayList<>(entregues(4));
        lista.add(entrega(new BigDecimal("200.00"), 11, 0, true));
        when(historico.entreguesDaRota(ORG, ORIGEM, DESTINO)).thenReturn(lista);

        Previsao p = service.obter(EMB);

        assertThat(p.semDados()).isFalse();
        assertThat(p.motivo()).isNull();
        assertThat(p.tamanhoAmostra()).isEqualTo(5);
        assertThat(p.portoSugerido()).isEqualTo("Santos");
        assertThat(p.sugestaoRota()).isEqualTo("Rota A");
        // tempo medio = (10*4 + 11) / 5 = 10,20 -> 11 dias (arredonda para cima)
        assertThat(p.etaPredito()).isEqualTo(LocalDate.of(2025, 3, 1).plusDays(11));
        // custo medio 120 - melhor alternativa (mesmo grupo, 120) = 0 -> sem economia
        assertThat(p.economiaEstimada()).isNull();
        assertThat(p.melhorTransportadora()).isEqualTo("Transp 1");
        assertThat(p.melhorTransportadoraId()).isEqualTo(T1.toString());
        assertThat(p.delayRiskScore()).isBetween(0, 100);
    }

    @Test
    void economiaSomenteQuandoPositiva() {
        // duas rotas no mesmo porto: Rota A (sem atraso, custo 100) e Rota B (atrasada, custo 300)
        List<EntregueRota> lista = new ArrayList<>(entregues(3));
        lista.add(entrega("Rota B", new BigDecimal("300.00"), 10, 2, false));
        lista.add(entrega("Rota B", new BigDecimal("300.00"), 10, 2, false));

        Previsao p = service.prever(linha(), 10, lista);

        assertThat(p.sugestaoRota()).isEqualTo("Rota A");
        // media (3*100 + 2*300) / 5 = 180; melhor = 100
        assertThat(p.economiaEstimada()).isEqualByComparingTo("80.00");
    }

    @Test
    void iaFalhandoMantemIndicadores() {
        when(historico.entreguesDaRota(ORG, ORIGEM, DESTINO)).thenReturn(entregues(5));
        LogisticsAiService ai = mock(LogisticsAiService.class);
        when(ai.generate(eq(ORG), eq(LogisticsInsightKind.EMBARQUE), eq(EMB), any()))
                .thenThrow(new IllegalStateException("provedor fora"));
        EmbarqueIaResumoService resumo = new EmbarqueIaResumoService(service, ai);

        Resultado r = resumo.resumir(EMB);

        assertThat(r.summary()).isNull();
        assertThat(r.aiNotice()).isEqualTo(EmbarqueIaResumoService.MSG_IA_INDISPONIVEL);
        assertThat(r.painel().previsao().semDados()).isFalse();
        assertThat(r.painel().previsao().delayRiskScore()).isBetween(0, 100);
        assertThat(r.painel().trackingStatus()).isNotNull();
    }

    @Test
    void franquiaEsgotadaUsaMensagemDaExcecao() {
        when(historico.entreguesDaRota(ORG, ORIGEM, DESTINO)).thenReturn(entregues(2));
        LogisticsAiService ai = mock(LogisticsAiService.class);
        when(ai.generate(any(), any(), any(), any())).thenThrow(new DomainException("AI_QUOTA_EXCEEDED",
                "Franquia de IA esgotada.") { });
        Resultado r = new EmbarqueIaResumoService(service, ai).resumir(EMB);

        assertThat(r.aiNotice()).isEqualTo("Franquia de IA esgotada.");
        assertThat(r.painel().previsao().semDados()).isTrue();
    }

    // ---- helpers ----

    private static List<EntregueRota> entregues(int n) {
        List<EntregueRota> l = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            l.add(entrega(new BigDecimal("100.00"), 10, 0, true));
        }
        return l;
    }

    private static EntregueRota entrega(BigDecimal custo, int tempo, int atraso, boolean noPrazo) {
        return entrega("Rota A", custo, tempo, atraso, noPrazo);
    }

    private static EntregueRota entrega(String rota, BigDecimal custo, int tempo, int atraso, boolean noPrazo) {
        return new EntregueRota(UUID.randomUUID(), ORIGEM, DESTINO, "Santos", rota, T1, "Transp 1", custo, tempo,
                atraso, noPrazo, true, new BigDecimal("100"), "MT");
    }

    private static EmbarqueLinha linha() {
        return new EmbarqueLinha(EMB, "EMB-1", null, null, null, null, null, null, null, null, null, null, null,
                null, null, null, T1, "Transp 1", null, null, null, ORIGEM, "Paranagu\u00e1", DESTINO, "Santos",
                null, null, LocalDate.of(2025, 3, 1), LocalDate.of(2025, 3, 15), null, null,
                ShipmentStatus.EM_TRANSITO, null, null, null, null, null, null, null, null, null, null, null,
                null, null, null, 0L);
    }
}
