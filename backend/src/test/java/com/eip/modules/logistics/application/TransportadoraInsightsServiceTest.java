package com.eip.modules.logistics.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.eip.modules.ai.domain.error.AiProviderUnavailableException;
import com.eip.modules.logistics.ai.LogisticsAiService;
import com.eip.modules.logistics.ai.LogisticsAiService.Insight;
import com.eip.modules.logistics.ai.LogisticsInsightKind;
import com.eip.modules.logistics.api.Indicador;
import com.eip.modules.logistics.application.TransportadoraApplicationService.Alerta;
import com.eip.modules.logistics.application.TransportadoraApplicationService.Desempenho;
import com.eip.modules.logistics.application.TransportadoraApplicationService.Detalhe;
import com.eip.modules.logistics.application.TransportadoraInsightsService.Insights;
import com.eip.modules.logistics.domain.model.LogisticsException;
import com.eip.modules.logistics.domain.port.out.TransportadoraConsultaPort.CadastroLinha;
import com.eip.platform.tenant.OrganizationContext;
import com.eip.platform.tenant.OrganizationContextHolder;
import com.eip.platform.tenant.OrganizationId;

class TransportadoraInsightsServiceTest {

    private static final UUID ORG = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID USER = UUID.fromString("00000000-0000-0000-0000-0000000000aa");
    private static final UUID ID = UUID.fromString("00000000-0000-0000-0000-00000000000a");

    private TransportadoraApplicationService transportadoras;
    private LogisticsAiService ai;
    private TransportadoraInsightsService service;

    @BeforeEach
    void setUp() {
        OrganizationContextHolder.set(OrganizationContext.authenticated(OrganizationId.of(ORG), USER));
        transportadoras = mock(TransportadoraApplicationService.class);
        ai = mock(LogisticsAiService.class);
        service = new TransportadoraInsightsService(transportadoras, ai);
        CadastroLinha c = new CadastroLinha(ID, "Alfa Transportes", null, "12345678000195", "RODOVIÁRIO", "BR",
                "SP", null, null, null, null, null, null, "ATIVA", null, null, 0);
        Desempenho d = new Desempenho(Indicador.de(60), Indicador.de(new BigDecimal("50.00")),
                Indicador.de(new BigDecimal("50.00")), Indicador.semDados("Sem entregas com ETA e ATA"),
                Indicador.de(new BigDecimal("200.00")), 3);
        Detalhe detalhe = new Detalhe(c, null, d, List.of(), 0, Indicador.de(60),
                List.of(new Alerta("MEDIUM", "SLA_BAIXO", "SLA de 50.00% abaixo de 80%")));
        when(transportadoras.detalhe(ID)).thenReturn(detalhe);
    }

    @AfterEach
    void tearDown() {
        OrganizationContextHolder.clear();
    }

    @Test
    void getSemCacheDevolveScoreEAlertasComIaNula() {
        when(ai.latest(ORG, LogisticsInsightKind.TRANSPORTADORA, ID)).thenReturn(Optional.empty());

        Insights r = service.ultimo(ID);

        assertThat(r.score().valor()).isEqualTo(60);
        assertThat(r.alertas()).extracting(Alerta::codigo).containsExactly("SLA_BAIXO");
        assertThat(r.ia()).isNull();
        verify(ai, never()).generate(any(), any(), any(), any());
    }

    @Test
    void getComCacheDevolveUltimoTextoComoCached() {
        when(ai.latest(ORG, LogisticsInsightKind.TRANSPORTADORA, ID)).thenReturn(Optional.of(
                new Insight("Resumo salvo", List.of("Revisar SLA"), "modelo-x", OffsetDateTime.now(), true, 0)));

        Insights r = service.ultimo(ID);

        assertThat(r.ia().resumo()).isEqualTo("Resumo salvo");
        assertThat(r.ia().cache()).isTrue();
        assertThat(r.ia().modelo()).isEqualTo("modelo-x");
        assertThat(r.ia().geradoEm()).isNotNull();
        assertThat(r.ia().motivoIndisponivel()).isNull();
    }

    @Test
    void postGeraTextoSobreIndicadoresJaCalculados() {
        when(ai.generate(eq(ORG), eq(LogisticsInsightKind.TRANSPORTADORA), eq(ID), any())).thenReturn(
                new Insight("Resumo novo", List.of(), "modelo-x", OffsetDateTime.now(), false, 0));

        Insights r = service.gerar(ID);

        assertThat(r.ia().resumo()).isEqualTo("Resumo novo");
        assertThat(r.ia().cache()).isFalse();
        assertThat(r.score().valor()).isEqualTo(60);
    }

    @Test
    void postComFalhaDeIaCapturaMotivoEMantemScoreEAlertas() {
        when(ai.generate(any(), any(), any(), any())).thenThrow(new AiProviderUnavailableException("fora", null));

        Insights r = service.gerar(ID);

        assertThat(r.ia().resumo()).isNull();
        assertThat(r.ia().sugestoes()).isEmpty();
        assertThat(r.ia().motivoIndisponivel()).isEqualTo("IA indisponível no momento");
        assertThat(r.score().valor()).isEqualTo(60);
        assertThat(r.alertas()).hasSize(1);
    }

    @Test
    void transportadoraInexistentePropagaNotFoundSemChamarIa() {
        UUID outro = UUID.randomUUID();
        when(transportadoras.detalhe(outro)).thenThrow(
                LogisticsException.notFound("TRANSPORTADORA_NOT_FOUND", "Transportadora não encontrada"));

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.gerar(outro))
                .isInstanceOfSatisfying(LogisticsException.class, e -> assertThat(e.httpStatus()).isEqualTo(404));
        verify(ai, never()).generate(any(), any(), any(), any());
    }

    @Test
    void indicadoresParaIaTraduzSemDadosEmTexto() {
        var m = TransportadoraInsightsService.indicadores(transportadoras.detalhe(ID));
        assertThat(m.get("tempoMedioEntregaDias")).isEqualTo("Sem dados");
        assertThat(m.get("sla")).isEqualTo(new BigDecimal("50.00"));
        assertThat(m.get("score")).isEqualTo(60);
    }
}
