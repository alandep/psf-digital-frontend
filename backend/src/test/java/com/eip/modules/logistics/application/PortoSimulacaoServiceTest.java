package com.eip.modules.logistics.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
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
import com.eip.modules.logistics.application.PortoSimulacaoService.Comando;
import com.eip.modules.logistics.application.PortoSimulacaoService.Simulacao;
import com.eip.modules.logistics.domain.model.LogisticsException;
import com.eip.modules.logistics.domain.port.out.PortoSimulacaoPort;
import com.eip.platform.tenant.OrganizationContext;
import com.eip.platform.tenant.OrganizationContextHolder;
import com.eip.platform.tenant.OrganizationId;

class PortoSimulacaoServiceTest {

    private static final UUID ORG = UUID.randomUUID();
    private static final UUID USER = UUID.randomUUID();
    private static final UUID PRODUTO = UUID.randomUUID();
    private static final UUID PORTO_A = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final UUID PORTO_B = UUID.fromString("00000000-0000-0000-0000-00000000000b");
    private static final LocalDate HOJE = LocalDate.of(2025, 3, 10);

    private final List<PortoSimulacaoPort.EmbarqueEntregueRota> historico = new ArrayList<>();
    private int chamadasIa;
    private RuntimeException falhaIa;

    private final PortoSimulacaoPort dados = new PortoSimulacaoPort() {
        @Override
        public Optional<ReferenciaPorto> referenciaPorto(String codigo) {
            return switch (codigo) {
                case "BRSSZ", "CNSHA" -> Optional.of(new ReferenciaPorto(codigo, "Porto " + codigo));
                default -> Optional.empty();
            };
        }

        @Override
        public boolean produtoExiste(UUID org, UUID produtoId) {
            return ORG.equals(org) && PRODUTO.equals(produtoId);
        }

        @Override
        public List<EmbarqueEntregueRota> entreguesDaRota(UUID org, String origem, String destino) {
            return List.copyOf(historico);
        }
    };

    private final LogisticsAiService ai = new LogisticsAiService(null, null) {
        @Override
        public Insight explain(UUID org, LogisticsInsightKind kind, Map<String, Object> indicators) {
            chamadasIa++;
            if (falhaIa != null) {
                throw falhaIa;
            }
            return new Insight("Explicação do resultado", List.of(), "modelo", OffsetDateTime.now(), false, 0);
        }
    };

    private final PortoSimulacaoService service = new PortoSimulacaoService(
            dados, new MotorIndicadoresService(), ai, TransactionOperations.withoutTransaction());

    @BeforeEach
    void setUp() {
        OrganizationContextHolder.set(OrganizationContext.authenticated(OrganizationId.of(ORG), USER));
    }

    @AfterEach
    void tearDown() {
        OrganizationContextHolder.clear();
    }

    private static Comando pedido(String produto, BigDecimal qtd, String origem, LocalDate data) {
        return new Comando(produto, qtd, origem, "CNSHA", "FOB", data);
    }

    private Comando valido() {
        return pedido(PRODUTO.toString(), BigDecimal.TEN, "BRSSZ", HOJE.plusDays(5));
    }

    private void entregue(UUID porto, String nome, String custo, int dias, int atraso) {
        LocalDate etd = LocalDate.of(2025, 1, 1);
        LocalDate eta = etd.plusDays(dias);
        historico.add(new PortoSimulacaoPort.EmbarqueEntregueRota(
                UUID.randomUUID(), porto, nome, null, etd, eta, eta.plusDays(atraso),
                new BigDecimal(custo), null, null, "BRL"));
    }

    @Test
    void amostraInsuficienteNaoChamaIaNemEstimaValores() {
        for (int i = 0; i < 4; i++) {
            entregue(PORTO_A, "Santos", "100", 20, 0);
        }

        Simulacao s = service.simular(valido(), HOJE);

        assertThat(s.resultado().semDados()).isTrue();
        assertThat(s.resultado().valor()).isNull();
        assertThat(s.resultado().motivo()).isEqualTo("Histórico insuficiente para simular esta rota");
        assertThat(s.explanation()).isNull();
        assertThat(chamadasIa).isZero();
    }

    @Test
    void ordenaAlternativasEDefineMelhorPeloContrato() {
        entregue(PORTO_A, "Santos", "100", 20, 0);
        entregue(PORTO_A, "Santos", "200", 22, 0);
        entregue(PORTO_A, "Santos", "300", 24, 0);
        entregue(PORTO_B, "Paranaguá", "50", 10, 3);
        entregue(PORTO_B, "Paranaguá", "70", 12, 0);

        Simulacao s = service.simular(valido(), HOJE);

        var r = s.resultado().valor();
        assertThat(r.sampleSize()).isEqualTo(5);
        assertThat(r.alternatives()).extracting(a -> a.position()).containsExactly(1, 2);
        assertThat(r.bestPort()).isEqualTo("Santos");
        assertThat(r.bestRoute()).isEqualTo("Rota direta");
        assertThat(r.estimatedCost()).isEqualByComparingTo("200.00");
        assertThat(r.estimatedTime()).isEqualByComparingTo("22.00");
        assertThat(r.delayRate()).isEqualByComparingTo("0");
        assertThat(r.eta()).isEqualTo(HOJE.plusDays(5).plusDays(22));
        assertThat(r.alternatives().get(1).port()).isEqualTo("Paranaguá");
        assertThat(r.alternatives().get(1).delayRate()).isEqualByComparingTo("0.5");
        assertThat(s.explanation()).isEqualTo("Explicação do resultado");
        assertThat(s.aiNotice()).isNull();
        assertThat(chamadasIa).isEqualTo(1);
    }

    @Test
    void falhaDaIaViraAiNoticeEMantemResultado() {
        for (int i = 0; i < 5; i++) {
            entregue(PORTO_A, "Santos", "100", 20, 0);
        }
        falhaIa = new IllegalStateException("franquia esgotada");

        Simulacao s = service.simular(valido(), HOJE);

        assertThat(s.resultado().semDados()).isFalse();
        assertThat(s.resultado().valor().bestPort()).isEqualTo("Santos");
        assertThat(s.explanation()).isNull();
        assertThat(s.aiNotice()).isEqualTo(PortoSimulacaoService.AI_NOTICE);
    }

    @Test
    void validaCamposComErro422PorCampo() {
        Comando ruim = new Comando("nao-uuid", BigDecimal.ZERO, "XXXXX", "YYYYY", "FOB", HOJE.minusDays(1));

        assertThatThrownBy(() -> service.simular(ruim, HOJE))
                .isInstanceOfSatisfying(LogisticsException.class, e -> {
                    assertThat(e.httpStatus()).isEqualTo(422);
                    assertThat(e.errors()).extracting(f -> f.field())
                            .containsExactlyInAnyOrder("date", "quantity", "product", "origin", "destination");
                });
        assertThat(chamadasIa).isZero();
    }

    @Test
    void aceitaDataDeHoje() {
        Comando hoje = pedido(PRODUTO.toString(), BigDecimal.ONE, "BRSSZ", HOJE);

        assertThat(service.simular(hoje, HOJE).resultado().semDados()).isTrue();
    }
}
