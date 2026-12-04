package com.eip.modules.logistics.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionOperations;

import com.eip.modules.logistics.ai.LogisticsAiService;
import com.eip.modules.logistics.ai.LogisticsInsightKind;
import com.eip.modules.logistics.api.MotorIndicadoresService;
import com.eip.modules.logistics.application.PortoInsightsService.Alerta;
import com.eip.modules.logistics.application.PortoInsightsService.Insights;
import com.eip.modules.logistics.domain.model.LogisticsException;
import com.eip.modules.logistics.domain.model.ShipmentStatus;
import com.eip.modules.logistics.domain.port.out.PortoConsultaPort;
import com.eip.modules.logistics.domain.port.out.PortoConsultaPort.EmbarqueDoPortoLinha;
import com.eip.modules.logistics.domain.port.out.PortoConsultaPort.EmbarquePortoLinha;
import com.eip.modules.logistics.domain.port.out.PortoConsultaPort.PortoCadastro;
import com.eip.modules.logistics.domain.port.out.PortoConsultaPort.PortoLinha;
import com.eip.platform.tenant.OrganizationContext;
import com.eip.platform.tenant.OrganizationContextHolder;
import com.eip.platform.tenant.OrganizationId;

class PortoInsightsServiceTest {

    private static final UUID ORG = UUID.randomUUID();
    private static final UUID PORTO_1 = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID PORTO_2 = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private static final UUID PORTO_3 = UUID.fromString("00000000-0000-0000-0000-000000000003");
    private static final LocalDate HOJE = LocalDate.now();

    private final List<PortoLinha> portos = new ArrayList<>();
    private final List<EmbarquePortoLinha> embarquesComPorto = new ArrayList<>();
    private final List<EmbarqueDoPortoLinha> embarquesDoPorto = new ArrayList<>();
    private Optional<LogisticsAiService.Insight> cache = Optional.empty();
    private RuntimeException falhaIa;
    private int geracoes;

    private final PortoConsultaPort consulta = new PortoConsultaPort() {
        @Override
        public List<PortoLinha> portos(UUID org) {
            return List.copyOf(portos);
        }

        @Override
        public Optional<PortoCadastro> cadastro(UUID org, UUID portoId) {
            return portos.stream().filter(p -> p.id().equals(portoId)).findFirst()
                    .map(p -> new PortoCadastro(p, null, null, List.of(), List.of(), List.of(), 0));
        }

        @Override
        public List<EmbarqueDoPortoLinha> embarquesDoPorto(UUID org, UUID portoId) {
            return List.copyOf(embarquesDoPorto);
        }

        @Override
        public List<EmbarquePortoLinha> embarquesComPorto(UUID org) {
            return List.copyOf(embarquesComPorto);
        }
    };

    private final LogisticsAiService ai = new LogisticsAiService(null, null) {
        @Override
        public Insight generate(UUID org, LogisticsInsightKind kind, UUID subjectId, Map<String, Object> ind) {
            geracoes++;
            if (falhaIa != null) {
                throw falhaIa;
            }
            return new Insight("Resumo", List.of(), "modelo", OffsetDateTime.now(), false, 0);
        }

        @Override
        public Optional<Insight> latest(UUID org, LogisticsInsightKind kind, UUID subjectId) {
            return cache;
        }
    };

    private final PortoInsightsService service = new PortoInsightsService(
            consulta, new MotorIndicadoresService(), ai, TransactionOperations.withoutTransaction());

    @BeforeEach
    void setUp() {
        OrganizationContextHolder.set(OrganizationContext.authenticated(OrganizationId.of(ORG), UUID.randomUUID()));
    }

    @AfterEach
    void tearDown() {
        OrganizationContextHolder.clear();
    }

    private static PortoLinha porto(UUID id, String nome, String status, Integer capacidade) {
        return new PortoLinha(id, "BR" + nome, nome, "BR" + nome, "BR", "Cidade", BigDecimal.ONE, BigDecimal.ONE,
                "MARÍTIMO", "Op", 1000L, status, "24h", 2, BigDecimal.TEN, 100L, 5, capacidade, 1, 1,
                Instant.now());
    }

    private void entregue(UUID portoDestino, int atrasoDias) {
        LocalDate eta = HOJE.minusDays(30);
        embarquesComPorto.add(new EmbarquePortoLinha(UUID.randomUUID(), null, portoDestino, null,
                ShipmentStatus.ENTREGUE, eta, eta.plusDays(atrasoDias)));
        embarquesDoPorto.add(new EmbarqueDoPortoLinha(UUID.randomUUID(), "E", null, null, List.of(), null, null,
                portoDestino, null, null, null, ShipmentStatus.ENTREGUE, null, eta, eta.plusDays(atrasoDias),
                null, null, null, null, null, null, null, null, null, null));
    }

    @Test
    void getNaoChamaIaESoDevolveResumoEmCache() {
        portos.add(porto(PORTO_1, "A", "OPERACIONAL", 10));

        Insights semCache = service.consultar(PORTO_1);
        assertThat(semCache.executiveSummary()).isNull();
        assertThat(semCache.aiNotice()).isNull();
        assertThat(semCache.cached()).isFalse();

        cache = Optional.of(new LogisticsAiService.Insight("Em cache", List.of(), "m", OffsetDateTime.now(), true, 0));
        Insights comCache = service.consultar(PORTO_1);
        assertThat(comCache.executiveSummary()).isEqualTo("Em cache");
        assertThat(comCache.cached()).isTrue();
        assertThat(comCache.model()).isEqualTo("m");
        assertThat(comCache.generatedAt()).isNotNull();
        assertThat(geracoes).isZero();
    }

    @Test
    void postGeraResumoEFalhaDeIaViraAiNotice() {
        portos.add(porto(PORTO_1, "A", "OPERACIONAL", 10));

        Insights ok = service.gerar(PORTO_1);
        assertThat(ok.executiveSummary()).isEqualTo("Resumo");
        assertThat(ok.model()).isEqualTo("modelo");

        falhaIa = new IllegalStateException("indisponível");
        Insights falha = service.gerar(PORTO_1);
        assertThat(falha.executiveSummary()).isNull();
        assertThat(falha.aiNotice()).isEqualTo(PortoInsightsService.AI_NOTICE);
        assertThat(falha.portRanking()).hasSize(1);
        assertThat(falha.logisticsScore()).isNotNull();
    }

    @Test
    void rankingPorScoreDecrescenteComSemDadosPorUltimo() {
        portos.add(porto(PORTO_1, "Beta", "OPERACIONAL", 10));
        portos.add(porto(PORTO_2, "Alfa", "OPERACIONAL", 10));
        portos.add(porto(PORTO_3, "Gama", "OPERACIONAL", 10));
        entregue(PORTO_1, 0);
        entregue(PORTO_3, 6);

        Insights i = service.consultar(PORTO_1);

        assertThat(i.portRanking()).extracting(r -> r.portId())
                .containsExactly(PORTO_1, PORTO_3, PORTO_2);
        assertThat(i.portRanking()).extracting(r -> r.position()).containsExactly(1, 2, 3);
        assertThat(i.portRanking().get(2).logisticsScore().semDados()).isTrue();
        assertThat(i.logisticsScore().valor()).isGreaterThan(i.portRanking().get(1).logisticsScore().valor());
    }

    @Test
    void alertasDeterministicosDoContrato() {
        portos.add(porto(PORTO_1, "A", "MANUTENÇÃO", null));
        for (int i = 0; i < 5; i++) {
            entregue(PORTO_1, i < 2 ? 3 : 0);
        }

        List<Alerta> alertas = service.consultar(PORTO_1).alerts();

        assertThat(alertas).extracting(a -> a.severity()).containsExactly("HIGH", "MEDIUM", "LOW");
    }

    @Test
    void semAlertaDeAtrasoComMenosDeCincoHistoricos() {
        portos.add(porto(PORTO_1, "A", "OPERACIONAL", 10));
        for (int i = 0; i < 4; i++) {
            entregue(PORTO_1, 5);
        }

        assertThat(service.consultar(PORTO_1).alerts()).isEmpty();
    }

    @Test
    void portoInexistenteDa404() {
        assertThatThrownBy(() -> service.consultar(UUID.randomUUID()))
                .isInstanceOfSatisfying(LogisticsException.class, e -> assertThat(e.httpStatus()).isEqualTo(404));
    }
}
