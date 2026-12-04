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
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.eip.modules.logistics.domain.model.HistoricoAlteracao.Tipo;
import com.eip.modules.logistics.domain.model.LogisticsException;
import com.eip.modules.logistics.domain.model.ShipmentStatus;
import com.eip.modules.logistics.domain.port.out.EmbarqueEscritaPort;
import com.eip.modules.logistics.domain.port.out.EmbarqueEscritaPort.EmbarqueDados;
import com.eip.platform.tenant.OrganizationContext;
import com.eip.platform.tenant.OrganizationContextHolder;
import com.eip.platform.tenant.OrganizationId;

class EmbarqueTransicaoServiceTest {

    private static final UUID ORG = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID USER = UUID.fromString("00000000-0000-0000-0000-0000000000aa");
    private static final UUID EMB = UUID.randomUUID();

    private EmbarqueEscritaPort escrita;
    private HistoricoAlteracoesService historico;
    private EmbarqueTransicaoService service;

    @BeforeEach
    void setUp() {
        OrganizationContextHolder.set(OrganizationContext.authenticated(OrganizationId.of(ORG), USER));
        escrita = mock(EmbarqueEscritaPort.class);
        historico = mock(HistoricoAlteracoesService.class);
        service = new EmbarqueTransicaoService(escrita, mock(EmbarqueApplicationService.class), historico);
        when(escrita.atualizar(eq(ORG), eq(USER), any())).thenAnswer(i -> i.getArgument(2));
    }

    @AfterEach
    void tearDown() {
        OrganizationContextHolder.clear();
    }

    private void embarqueEm(ShipmentStatus status) {
        when(escrita.buscar(ORG, EMB)).thenReturn(Optional.of(new EmbarqueDados(EMB, "A-1", null,
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), BigDecimal.TEN, "MT", "FOB", "MARITIMO",
                null, null, null, null, "FCL", UUID.randomUUID(), UUID.randomUUID(), null, null,
                LocalDate.of(2025, 1, 1), LocalDate.of(2025, 2, 1), null, null, status, null, null, null,
                "BRL", List.of(), 2L)));
    }

    @Test
    void transicoesValidasGravamEHistoricoTransicao() {
        for (ShipmentStatus origem : ShipmentStatus.values()) {
            for (ShipmentStatus destino : origem.allowedTargets()) {
                org.mockito.Mockito.clearInvocations(escrita, historico);
                embarqueEm(origem);
                service.transicionar(EMB, destino);
                ArgumentCaptor<EmbarqueDados> dados = ArgumentCaptor.forClass(EmbarqueDados.class);
                verify(escrita).atualizar(eq(ORG), eq(USER), dados.capture());
                assertThat(dados.getValue().status()).isEqualTo(destino);
                @SuppressWarnings("unchecked")
                ArgumentCaptor<Map<String, Object>> campos = ArgumentCaptor.forClass(Map.class);
                verify(historico).registrar(eq(Tipo.EMBARQUE), eq(EMB), eq("TRANSICAO"), campos.capture());
                assertThat(campos.getValue()).containsOnlyKeys("shipmentStatus");
            }
        }
    }

    @Test
    void concluirSemAtaNaoInventaAta() {
        embarqueEm(ShipmentStatus.EM_TRANSITO);
        service.transicionar(EMB, ShipmentStatus.ENTREGUE);
        ArgumentCaptor<EmbarqueDados> dados = ArgumentCaptor.forClass(EmbarqueDados.class);
        verify(escrita).atualizar(eq(ORG), eq(USER), dados.capture());
        assertThat(dados.getValue().ata()).isNull();
    }

    @Test
    void transicoesInvalidasGeram422NoCampoShipmentStatus() {
        for (ShipmentStatus origem : ShipmentStatus.values()) {
            for (ShipmentStatus destino : ShipmentStatus.values()) {
                if (origem.canTransitionTo(destino)) {
                    continue;
                }
                embarqueEm(origem);
                assertThatThrownBy(() -> service.transicionar(EMB, destino))
                        .isInstanceOfSatisfying(LogisticsException.class, e -> {
                            assertThat(e.httpStatus()).isEqualTo(422);
                            assertThat(e.errors().get(0).field()).isEqualTo("shipmentStatus");
                        });
            }
        }
        verify(escrita, never()).atualizar(any(), any(), any());
        verify(historico, never()).registrar(any(), any(), any(), any());
    }
}
