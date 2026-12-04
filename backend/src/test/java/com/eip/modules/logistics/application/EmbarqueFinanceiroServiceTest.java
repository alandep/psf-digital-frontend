package com.eip.modules.logistics.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.eip.modules.integration.api.PtaxLookupApi;
import com.eip.modules.integration.api.PtaxLookupApi.Cotacao;
import com.eip.modules.logistics.api.Indicador;
import com.eip.modules.logistics.application.EmbarqueFinanceiroService.Edicao;
import com.eip.modules.logistics.application.EmbarqueFinanceiroService.Visao;
import com.eip.modules.logistics.domain.model.HistoricoAlteracao.Tipo;
import com.eip.modules.logistics.domain.model.LogisticsException;
import com.eip.modules.logistics.domain.model.ShipmentStatus;
import com.eip.modules.logistics.domain.port.out.EmbarqueEscritaPort;
import com.eip.modules.logistics.domain.port.out.EmbarqueEscritaPort.EmbarqueDados;
import com.eip.platform.tenant.OrganizationContext;
import com.eip.platform.tenant.OrganizationContextHolder;
import com.eip.platform.tenant.OrganizationId;

class EmbarqueFinanceiroServiceTest {

    private static final UUID ORG = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID USER = UUID.fromString("00000000-0000-0000-0000-0000000000aa");
    private static final UUID ID = UUID.randomUUID();
    private static final UUID REF = UUID.randomUUID();

    private EmbarqueEscritaPort escrita;
    private HistoricoAlteracoesService historico;
    private EmbarqueFinanceiroService service;
    private Optional<Cotacao> cotacaoFalsa = Optional.empty();
    private String moedaConsultada;
    private LocalDate dataConsultada;

    /** Porta PTAX falsa: devolve a cotacao configurada no teste. */
    private final PtaxLookupApi ptaxFalsa = (moeda, data) -> {
        moedaConsultada = moeda;
        dataConsultada = data;
        return cotacaoFalsa;
    };

    @BeforeEach
    void setUp() {
        OrganizationContextHolder.set(OrganizationContext.authenticated(OrganizationId.of(ORG), USER));
        escrita = mock(EmbarqueEscritaPort.class);
        historico = mock(HistoricoAlteracoesService.class);
        service = new EmbarqueFinanceiroService(escrita, historico, ptaxFalsa);
        when(escrita.atualizar(eq(ORG), eq(USER), any())).thenAnswer(i -> {
            EmbarqueDados d = i.getArgument(2);
            return dados(d.freightCost(), d.insuranceCost(), d.portCharges(), d.currency(), d.version() + 1);
        });
    }

    @AfterEach
    void tearDown() {
        OrganizationContextHolder.clear();
    }

    private static EmbarqueDados dados(BigDecimal f, BigDecimal s, BigDecimal t, String moeda, long version) {
        return new EmbarqueDados(ID, "EMB-1", null, REF, REF, REF,
                BigDecimal.TEN, "MT", "FOB", "MARITIMO", null, null, null, null, "FCL", REF,
                REF, null, null, null, null, null, null, ShipmentStatus.PLANEJADO, f, s, t,
                moeda, List.of(), version);
    }

    private static BigDecimal bd(String v) {
        return new BigDecimal(v);
    }

    private static LogisticsException erro(Runnable r) {
        try {
            r.run();
        } catch (LogisticsException e) {
            return e;
        }
        throw new AssertionError("LogisticsException esperada");
    }

    // ---- soma ----

    @Test
    void totalSomaFreteSeguroETaxas() {
        assertThat(EmbarqueFinanceiroService.totalCost(bd("100.50"), bd("20"), bd("4.50")))
                .isEqualByComparingTo("125.00");
    }

    @Test
    void parcelaAusenteContaZero() {
        assertThat(EmbarqueFinanceiroService.totalCost(null, bd("20"), null)).isEqualByComparingTo("20");
        assertThat(EmbarqueFinanceiroService.totalCost(null, null, null)).isEqualByComparingTo("0");
    }

    // ---- conversao ----

    @Test
    void conversaoUsaPtaxDeVendaComDataDaCotacaoEDataSolicitada() {
        when(escrita.buscar(ORG, ID)).thenReturn(Optional.of(dados(bd("1000"), bd("100"), null, "USD", 3L)));
        LocalDate pedida = LocalDate.now().minusDays(1);
        cotacaoFalsa = Optional.of(new Cotacao("USD", pedida, pedida.minusDays(1), bd("5.1234")));

        Visao v = service.obter(ID, pedida);

        assertThat(moedaConsultada).isEqualTo("USD");
        assertThat(dataConsultada).isEqualTo(pedida);
        assertThat(v.totalCost()).isEqualByComparingTo("1100");
        assertThat(v.totalCostBrl().semDados()).isFalse();
        assertThat(v.totalCostBrl().valor()).isEqualByComparingTo("5635.74");
        assertThat(v.ptaxDate()).isEqualTo(pedida.minusDays(1));
        assertThat(v.requestedDate()).isEqualTo(pedida);
        assertThat(v.currency()).isEqualTo("USD");
        assertThat(v.version()).isEqualTo(3L);
    }

    @Test
    void ptaxIndisponivelDeixaSemDadosEMantemValorOriginal() {
        when(escrita.buscar(ORG, ID)).thenReturn(Optional.of(dados(bd("1000"), null, null, "EUR", 0L)));
        cotacaoFalsa = Optional.empty();

        Visao v = service.obter(ID, null);

        Indicador<BigDecimal> brl = v.totalCostBrl();
        assertThat(brl.semDados()).isTrue();
        assertThat(brl.valor()).isNull();
        assertThat(brl.motivo()).isNotBlank();
        assertThat(v.totalCost()).isEqualByComparingTo("1000");
        assertThat(v.currency()).isEqualTo("EUR");
        assertThat(v.ptaxDate()).isNull();
        assertThat(v.requestedDate()).isEqualTo(LocalDate.now());
    }

    @Test
    void moedaBrlNaoConverteNemConsultaPtax() {
        when(escrita.buscar(ORG, ID)).thenReturn(Optional.of(dados(bd("10"), bd("5"), null, "BRL", 0L)));
        cotacaoFalsa = Optional.of(new Cotacao("BRL", LocalDate.now(), LocalDate.now(), bd("9")));

        Visao v = service.obter(ID, null);

        assertThat(moedaConsultada).isNull();
        assertThat(v.totalCostBrl().valor()).isEqualByComparingTo("15");
        assertThat(v.ptaxRate()).isNull();
        assertThat(v.ptaxDate()).isNull();
    }

    @Test
    void dataFuturaGera422NoCampoData() {
        when(escrita.buscar(ORG, ID)).thenReturn(Optional.of(dados(null, null, null, "USD", 0L)));
        LogisticsException e = erro(() -> service.obter(ID, LocalDate.now().plusDays(1)));
        assertThat(e.httpStatus()).isEqualTo(422);
        assertThat(e.errors().get(0).field()).isEqualTo("data");
    }

    @Test
    void embarqueInexistenteGera404() {
        when(escrita.buscar(ORG, ID)).thenReturn(Optional.empty());
        assertThat(erro(() -> service.obter(ID, null)).httpStatus()).isEqualTo(404);
    }

    // ---- edicao ----

    @Test
    void custoNegativoGera422NoCampo() {
        when(escrita.buscar(ORG, ID)).thenReturn(Optional.of(dados(null, null, null, "USD", 1L)));
        LogisticsException e = erro(() -> service.atualizar(ID,
                new Edicao(bd("-1"), null, bd("-2"), "USD", 1L)));
        assertThat(e.httpStatus()).isEqualTo(422);
        assertThat(e.errors()).extracting(LogisticsException.FieldIssue::field)
                .containsExactly("freightCost", "portCharges");
        verify(escrita, never()).atualizar(any(), any(), any());
    }

    @Test
    void versaoDivergenteGera409() {
        when(escrita.buscar(ORG, ID)).thenReturn(Optional.of(dados(null, null, null, "USD", 5L)));
        LogisticsException e = erro(() -> service.atualizar(ID, new Edicao(bd("1"), null, null, "USD", 4L)));
        assertThat(e.httpStatus()).isEqualTo(409);
        assertThat(e.errors().get(0).field()).isEqualTo("version");
        verify(escrita, never()).atualizar(any(), any(), any());
    }

    @Test
    @SuppressWarnings("unchecked")
    void edicaoGravaHistoricoSoComCamposAlterados() {
        when(escrita.buscar(ORG, ID)).thenReturn(Optional.of(dados(bd("10"), bd("5"), null, "USD", 2L)));

        Visao v = service.atualizar(ID, new Edicao(bd("10.00"), bd("7"), null, "USD", 2L));

        org.mockito.ArgumentCaptor<Map<String, Object>> campos = org.mockito.ArgumentCaptor.forClass(Map.class);
        verify(historico).registrar(eq(Tipo.EMBARQUE), eq(ID), eq("FINANCEIRO"), campos.capture());
        assertThat(campos.getValue()).containsOnlyKeys("insuranceCost");
        assertThat(v.version()).isEqualTo(3L);
        assertThat(v.totalCost()).isEqualByComparingTo("17");
    }

    @Test
    void edicaoSemMudancaNaoGravaHistorico() {
        when(escrita.buscar(ORG, ID)).thenReturn(Optional.of(dados(bd("10"), null, null, "BRL", 2L)));
        service.atualizar(ID, new Edicao(bd("10"), null, null, "BRL", 2L));
        verify(historico, never()).registrar(any(), any(), any(), any());
    }
}
