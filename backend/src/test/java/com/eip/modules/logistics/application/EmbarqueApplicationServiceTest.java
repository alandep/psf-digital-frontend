package com.eip.modules.logistics.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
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
import org.mockito.ArgumentCaptor;

import com.eip.modules.logistics.api.IndicadoresListaEmbarquesService;
import com.eip.modules.logistics.api.MotorIndicadoresService;
import com.eip.modules.logistics.application.EmbarqueApplicationService.Comando;
import com.eip.modules.logistics.application.EmbarqueApplicationService.ContainerComando;
import com.eip.modules.logistics.domain.model.HistoricoAlteracao.Tipo;
import com.eip.modules.logistics.domain.model.LogisticsException;
import com.eip.modules.logistics.domain.model.ShipmentStatus;
import com.eip.modules.logistics.domain.port.out.EmbarqueConsultaPort;
import com.eip.modules.logistics.domain.port.out.EmbarqueConsultaPort.EmbarqueLinha;
import com.eip.modules.logistics.domain.port.out.EmbarqueEscritaPort;
import com.eip.modules.logistics.domain.port.out.EmbarqueEscritaPort.Cadastro;
import com.eip.modules.logistics.domain.port.out.EmbarqueEscritaPort.EmbarqueDados;
import com.eip.platform.error.ConcurrentModificationConflictException;
import com.eip.platform.tenant.OrganizationContext;
import com.eip.platform.tenant.OrganizationContextHolder;
import com.eip.platform.tenant.OrganizationId;

class EmbarqueApplicationServiceTest {

    private static final UUID ORG = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID USER = UUID.fromString("00000000-0000-0000-0000-0000000000aa");
    private static final UUID EXP = UUID.randomUUID();
    private static final UUID IMP = UUID.randomUUID();
    private static final UUID PROD = UUID.randomUUID();
    private static final UUID ORIGEM = UUID.randomUUID();
    private static final UUID DESTINO = UUID.randomUUID();

    private EmbarqueEscritaPort escrita;
    private EmbarqueConsultaPort consulta;
    private HistoricoAlteracoesService historico;
    private EmbarqueApplicationService service;

    @BeforeEach
    void setUp() {
        OrganizationContextHolder.set(OrganizationContext.authenticated(OrganizationId.of(ORG), USER));
        escrita = mock(EmbarqueEscritaPort.class);
        consulta = mock(EmbarqueConsultaPort.class);
        historico = mock(HistoricoAlteracoesService.class);
        service = new EmbarqueApplicationService(escrita, consulta,
                new IndicadoresListaEmbarquesService(new MotorIndicadoresService()), historico);
        when(escrita.existe(eq(ORG), any(Cadastro.class), any(UUID.class))).thenReturn(true);
        when(escrita.criar(eq(ORG), eq(USER), any())).thenAnswer(i -> i.getArgument(2));
        when(escrita.atualizar(eq(ORG), eq(USER), any())).thenAnswer(i -> {
            EmbarqueDados d = i.getArgument(2);
            return dados(d.id(), d.shipmentNumber(), d.quantity(), d.status(), d.version() + 1);
        });
        when(consulta.taxaAtrasoPorTransportadora(ORG)).thenReturn(Map.of());
        when(consulta.taxaAtrasoPorPortoDestino(ORG)).thenReturn(Map.of());
        when(consulta.containersDe(eq(ORG), any())).thenReturn(Map.of());
        when(consulta.porId(eq(ORG), any(UUID.class))).thenAnswer(i -> Optional.of(linha(i.getArgument(1))));
    }

    @AfterEach
    void tearDown() {
        OrganizationContextHolder.clear();
    }

    private static Comando comando(String numero, BigDecimal quantidade, Long version) {
        return new Comando(numero, null, EXP, IMP, PROD, quantidade, "MT", "FOB", "MARITIMO", null, null,
                null, null, "FCL", List.of(), ORIGEM, DESTINO, null, null, null, null, null, null, null,
                null, null, null, "BRL", version);
    }

    private static EmbarqueDados dados(UUID id, String numero, BigDecimal qtd, ShipmentStatus status, long version) {
        return new EmbarqueDados(id, numero, null, EXP, IMP, PROD, qtd, "MT", "FOB", "MARITIMO", null, null,
                null, null, "FCL", ORIGEM, DESTINO, null, null, null, null, null, null, status,
                null, null, null, "BRL", List.of(), version);
    }

    private static EmbarqueLinha linha(UUID id) {
        return new EmbarqueLinha(id, "EMB-X", null, EXP, "Exportador", IMP, "Importador", PROD, "Soja",
                BigDecimal.TEN, "MT", "FOB", "MARITIMO", null, null, null, null, null, null, null, "FCL",
                ORIGEM, "Santos", DESTINO, "Shanghai", null, null, null, null, null, null,
                ShipmentStatus.PLANEJADO, null, null, null, null, null, null, null, null, null, "BRL",
                null, null, null, null, 0L);
    }

    private static LogisticsException erro(Runnable r) {
        try {
            r.run();
        } catch (LogisticsException e) {
            return e;
        }
        throw new AssertionError("LogisticsException esperada");
    }

    @Test
    void criarSemNumeroGeraEmbAnoSequencialEGravaHistorico() {
        when(escrita.maiorSequencial(eq(ORG), anyString())).thenReturn(7);
        service.criar(comando("  ", BigDecimal.TEN, null));
        ArgumentCaptor<EmbarqueDados> cap = ArgumentCaptor.forClass(EmbarqueDados.class);
        verify(escrita).criar(eq(ORG), eq(USER), cap.capture());
        assertThat(cap.getValue().shipmentNumber()).isEqualTo("EMB-" + LocalDate.now().getYear() + "-00008");
        assertThat(cap.getValue().status()).isEqualTo(ShipmentStatus.PLANEJADO);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> campos = ArgumentCaptor.forClass(Map.class);
        verify(historico).registrar(eq(Tipo.EMBARQUE), any(UUID.class), eq("CRIACAO"), campos.capture());
        assertThat(campos.getValue()).containsKey("quantity");
    }

    @Test
    void quantidadeNaoPositivaGera422NoCampoQuantity() {
        LogisticsException e = erro(() -> service.criar(comando("A-1", BigDecimal.ZERO, null)));
        assertThat(e.httpStatus()).isEqualTo(422);
        assertThat(e.errors()).extracting(LogisticsException.FieldIssue::field).contains("quantity");
        verify(escrita, never()).criar(any(), any(), any());
    }

    @Test
    void numeroDuplicadoGera409() {
        when(escrita.numeroExiste(ORG, "A-1", null)).thenReturn(true);
        LogisticsException e = erro(() -> service.criar(comando("A-1", BigDecimal.TEN, null)));
        assertThat(e.httpStatus()).isEqualTo(409);
        assertThat(e.getMessage()).isEqualTo("N\u00famero de embarque j\u00e1 cadastrado");
        assertThat(e.errors().get(0).field()).isEqualTo("shipmentNumber");
    }

    @Test
    void identificadorDeOutroTenantGera422NoCampo() {
        when(escrita.existe(ORG, Cadastro.CLIENTE, EXP)).thenReturn(false);
        LogisticsException e = erro(() -> service.criar(comando("A-1", BigDecimal.TEN, null)));
        assertThat(e.httpStatus()).isEqualTo(422);
        assertThat(e.errors()).extracting(LogisticsException.FieldIssue::field).containsExactly("exporterId");
    }

    @Test
    void atualizarComVersaoDivergenteGera409() {
        UUID id = UUID.randomUUID();
        when(escrita.buscar(ORG, id)).thenReturn(Optional.of(dados(id, "A-1", BigDecimal.TEN, ShipmentStatus.PLANEJADO, 3)));
        LogisticsException e = erro(() -> service.atualizar(id, comando("A-1", BigDecimal.TEN, 2L)));
        assertThat(e.httpStatus()).isEqualTo(409);
        assertThat(e.errors().get(0).field()).isEqualTo("version");
        verify(escrita, never()).atualizar(any(), any(), any());
    }

    @Test
    void conflitoOtimistaDoAdapterViraLogisticsException409() {
        UUID id = UUID.randomUUID();
        when(escrita.buscar(ORG, id)).thenReturn(Optional.of(dados(id, "A-1", BigDecimal.TEN, ShipmentStatus.PLANEJADO, 3)));
        doThrow(new ConcurrentModificationConflictException("x"))
                .when(escrita).atualizar(eq(ORG), eq(USER), any());
        LogisticsException e = erro(() -> service.atualizar(id, comando("A-1", BigDecimal.TEN, 3L)));
        assertThat(e.httpStatus()).isEqualTo(409);
    }

    @Test
    void atualizarGravaSomenteCamposAlteradosComValorAnteriorENovo() {
        UUID id = UUID.randomUUID();
        when(escrita.buscar(ORG, id)).thenReturn(Optional.of(dados(id, "A-1", new BigDecimal("10.000"), ShipmentStatus.PLANEJADO, 3)));
        service.atualizar(id, comando("A-1", new BigDecimal("25"), 3L));
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> campos = ArgumentCaptor.forClass(Map.class);
        verify(historico).registrar(eq(Tipo.EMBARQUE), eq(id), eq("EDICAO"), campos.capture());
        assertThat(campos.getValue()).containsOnlyKeys("quantity");
        assertThat(campos.getValue().get("quantity")).isEqualTo(Map.of("de", "10", "para", "25"));
    }

    @Test
    void atualizarComContainerRepetidoGera409() {
        UUID id = UUID.randomUUID();
        when(escrita.buscar(ORG, id)).thenReturn(Optional.of(dados(id, "A-1", BigDecimal.TEN, ShipmentStatus.PLANEJADO, 0)));
        Comando base = comando("A-1", BigDecimal.TEN, 0L);
        ContainerComando c = new ContainerComando(null, "CSQU3054383", "40HQ", null, null, null, null, null);
        Comando cmd = new Comando(base.shipmentNumber(), null, EXP, IMP, PROD, base.quantity(), "MT", null, null,
                null, null, null, null, null, List.of(c, c), ORIGEM, DESTINO, null, null, null, null, null,
                null, null, null, null, null, null, 0L);
        LogisticsException e = erro(() -> service.atualizar(id, cmd));
        assertThat(e.httpStatus()).isEqualTo(409);
        assertThat(e.errors().get(0).field()).isEqualTo("containers[1].containerNumber");
    }

    @Test
    void excluirSoPlanejadoSemDocumentos() {
        UUID id = UUID.randomUUID();
        when(escrita.buscar(ORG, id)).thenReturn(Optional.of(dados(id, "A-1", BigDecimal.TEN, ShipmentStatus.EM_TRANSITO, 0)));
        assertThat(erro(() -> service.excluir(id)).httpStatus()).isEqualTo(409);

        when(escrita.buscar(ORG, id)).thenReturn(Optional.of(dados(id, "A-1", BigDecimal.TEN, ShipmentStatus.PLANEJADO, 0)));
        when(escrita.temDocumentosVinculados(ORG, id)).thenReturn(true);
        assertThat(erro(() -> service.excluir(id)).httpStatus()).isEqualTo(409);
        verify(escrita, never()).excluir(any(), any());

        when(escrita.temDocumentosVinculados(ORG, id)).thenReturn(false);
        service.excluir(id);
        verify(escrita).excluir(ORG, id);
        verify(historico).registrar(eq(Tipo.EMBARQUE), eq(id), eq("EXCLUSAO"), any());
    }

    @Test
    void excluirInexistenteGera404() {
        UUID id = UUID.randomUUID();
        when(escrita.buscar(ORG, id)).thenReturn(Optional.empty());
        assertThat(erro(() -> service.excluir(id)).httpStatus()).isEqualTo(404);
    }
}
