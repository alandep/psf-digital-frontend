package com.eip.modules.logistics.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.eip.modules.logistics.application.EmbarqueApplicationService.ContainerComando;
import com.eip.modules.logistics.domain.model.HistoricoAlteracao.Tipo;
import com.eip.modules.logistics.domain.model.LogisticsException;
import com.eip.modules.logistics.domain.model.ShipmentStatus;
import com.eip.modules.logistics.domain.port.out.EmbarqueEscritaPort;
import com.eip.modules.logistics.domain.port.out.EmbarqueEscritaPort.ContainerDados;
import com.eip.modules.logistics.domain.port.out.EmbarqueEscritaPort.EmbarqueDados;
import com.eip.platform.tenant.OrganizationContext;
import com.eip.platform.tenant.OrganizationContextHolder;
import com.eip.platform.tenant.OrganizationId;

class EmbarqueContainerServiceTest {

    private static final UUID ORG = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID USER = UUID.fromString("00000000-0000-0000-0000-0000000000aa");
    private static final UUID EMB = UUID.randomUUID();
    private static final UUID EXISTENTE = UUID.randomUUID();

    private EmbarqueEscritaPort escrita;
    private HistoricoAlteracoesService historico;
    private EmbarqueContainerService service;

    @BeforeEach
    void setUp() {
        OrganizationContextHolder.set(OrganizationContext.authenticated(OrganizationId.of(ORG), USER));
        escrita = mock(EmbarqueEscritaPort.class);
        historico = mock(HistoricoAlteracoesService.class);
        service = new EmbarqueContainerService(escrita, mock(EmbarqueApplicationService.class), historico);
        when(escrita.buscar(ORG, EMB)).thenReturn(Optional.of(embarque(List.of(
                new ContainerDados(EXISTENTE, "CSQU3054383", "40HC", null, null, null, null, null)))));
        when(escrita.atualizar(eq(ORG), eq(USER), any())).thenAnswer(i -> i.getArgument(2));
    }

    @AfterEach
    void tearDown() {
        OrganizationContextHolder.clear();
    }

    private static EmbarqueDados embarque(List<ContainerDados> containers) {
        return new EmbarqueDados(EMB, "A-1", null, UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                BigDecimal.TEN, "MT", "FOB", "MARITIMO", null, null, null, null, "FCL", UUID.randomUUID(),
                UUID.randomUUID(), null, null, null, null, null, null, ShipmentStatus.PLANEJADO,
                null, null, null, "BRL", containers, 4L);
    }

    private static ContainerComando container(String numero, String tipo, String tara, String liquido, String bruto) {
        return new ContainerComando(null, numero, tipo, null, dec(tara), dec(bruto), dec(liquido), null);
    }

    private static BigDecimal dec(String v) {
        return v == null ? null : new BigDecimal(v);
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
    void adicionaContainerValidoPersisteEGravaHistorico() {
        service.adicionar(EMB, container("MSKU9070323", "40HQ", "3800", "26000", "29800.005"));
        ArgumentCaptor<EmbarqueDados> cap = ArgumentCaptor.forClass(EmbarqueDados.class);
        verify(escrita).atualizar(eq(ORG), eq(USER), cap.capture());
        assertThat(cap.getValue().containers()).extracting(ContainerDados::numero)
                .containsExactly("CSQU3054383", "MSKU9070323");
        assertThat(cap.getValue().version()).isEqualTo(4L);
        verify(historico).registrar(eq(Tipo.EMBARQUE), eq(EMB), eq("CONTAINER_ADICIONADO"), any());
    }

    @Test
    void numeroForaDeIsoGera422NoCampo() {
        LogisticsException e = erro(() -> service.adicionar(EMB, container("MSKU9070320", "40HQ", null, null, null)));
        assertThat(e.httpStatus()).isEqualTo(422);
        assertThat(e.errors()).extracting(LogisticsException.FieldIssue::field)
                .containsExactly("containers[0].containerNumber");
        verify(escrita, never()).atualizar(any(), any(), any());
    }

    @Test
    void pesoBrutoDiferenteDeTaraMaisLiquidoGera422() {
        LogisticsException e = erro(() -> service.adicionar(EMB,
                container("MSKU9070323", "20GP", "3800", "26000", "29800.02")));
        assertThat(e.httpStatus()).isEqualTo(422);
        assertThat(e.errors()).extracting(LogisticsException.FieldIssue::field)
                .containsExactly("containers[0].grossWeight");
    }

    @Test
    void pesosParciaisNaoSaoValidados() {
        service.adicionar(EMB, container("MSKU9070323", "BULK", "3800", null, "1"));
        verify(escrita).atualizar(eq(ORG), eq(USER), any());
    }

    @Test
    void tipoForaDoVocabularioGera422() {
        LogisticsException e = erro(() -> service.adicionar(EMB, container("MSKU9070323", "45HC", null, null, null)));
        assertThat(e.httpStatus()).isEqualTo(422);
        assertThat(e.errors()).extracting(LogisticsException.FieldIssue::field)
                .containsExactly("containers[0].containerType");
    }

    @Test
    void containerRepetidoGera409DuplicateContainer() {
        LogisticsException e = erro(() -> service.adicionar(EMB, container("CSQU3054383", "40HC", null, null, null)));
        assertThat(e.httpStatus()).isEqualTo(409);
        assertThat(e.code()).isEqualTo("DUPLICATE_CONTAINER");
        verify(escrita, never()).atualizar(any(), any(), any());
    }

    @Test
    void embarqueInexistenteGera404() {
        UUID outro = UUID.randomUUID();
        when(escrita.buscar(ORG, outro)).thenReturn(Optional.empty());
        LogisticsException e = erro(() -> service.adicionar(outro, container("MSKU9070323", "40HC", null, null, null)));
        assertThat(e.httpStatus()).isEqualTo(404);
    }

    @Test
    void removeContainerExistenteEGravaHistorico() {
        service.remover(EMB, EXISTENTE);
        ArgumentCaptor<EmbarqueDados> cap = ArgumentCaptor.forClass(EmbarqueDados.class);
        verify(escrita).atualizar(eq(ORG), eq(USER), cap.capture());
        assertThat(cap.getValue().containers()).isEmpty();
        verify(historico).registrar(eq(Tipo.EMBARQUE), eq(EMB), eq("CONTAINER_REMOVIDO"), any());
    }

    @Test
    void removerContainerInexistenteGera404() {
        LogisticsException e = erro(() -> service.remover(EMB, UUID.randomUUID()));
        assertThat(e.httpStatus()).isEqualTo(404);
        verify(escrita, never()).atualizar(any(), any(), any());
    }
}
