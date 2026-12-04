package com.eip.modules.logistics.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.eip.modules.logistics.domain.model.LogisticsException;
import com.eip.modules.logistics.domain.model.ShipmentStatus;
import com.eip.modules.logistics.domain.port.out.EmbarqueEscritaPort;
import com.eip.modules.logistics.domain.port.out.EmbarqueEscritaPort.EmbarqueDados;
import com.eip.platform.tenant.OrganizationContext;
import com.eip.platform.tenant.OrganizationContextHolder;
import com.eip.platform.tenant.OrganizationId;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;

/**
 * Feature: logistica-embarques-portos-transportadoras-producao, Property 7: Transicoes de status do embarque.
 *
 * <p><b>Validates: Requirements 7.11</b>
 */
class EmbarqueTransicaoServicePropertyTest {

    private static final UUID ORG = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID USER = UUID.fromString("00000000-0000-0000-0000-0000000000aa");
    private static final UUID EMB = UUID.fromString("00000000-0000-0000-0000-0000000000bb");

    private static final Set<List<ShipmentStatus>> MATRIZ = Set.of(
            List.of(ShipmentStatus.PLANEJADO, ShipmentStatus.EM_TRANSITO),
            List.of(ShipmentStatus.EM_TRANSITO, ShipmentStatus.ENTREGUE),
            List.of(ShipmentStatus.PLANEJADO, ShipmentStatus.CANCELADO),
            List.of(ShipmentStatus.EM_TRANSITO, ShipmentStatus.CANCELADO));

    @Property(tries = 100)
    void canTransitionToAceitaSeESomenteSeParEstaNaMatriz(@ForAll ShipmentStatus atual,
            @ForAll ShipmentStatus destino) {
        assertThat(atual.canTransitionTo(destino)).isEqualTo(MATRIZ.contains(List.of(atual, destino)));
    }

    @Property(tries = 100)
    void servicoAceitaParesDaMatrizERejeitaOsDemaisCom422(@ForAll ShipmentStatus atual,
            @ForAll ShipmentStatus destino) {
        OrganizationContextHolder.set(OrganizationContext.authenticated(OrganizationId.of(ORG), USER));
        try {
            EmbarqueEscritaPort escrita = mock(EmbarqueEscritaPort.class);
            when(escrita.buscar(ORG, EMB)).thenReturn(Optional.of(new EmbarqueDados(EMB, "A-1", null,
                    UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), BigDecimal.TEN, "MT", "FOB",
                    "MARITIMO", null, null, null, null, "FCL", UUID.randomUUID(), UUID.randomUUID(), null, null,
                    LocalDate.of(2025, 1, 1), LocalDate.of(2025, 2, 1), null, null, atual, null, null, null,
                    "BRL", List.of(), 2L)));
            when(escrita.atualizar(eq(ORG), eq(USER), any())).thenAnswer(i -> i.getArgument(2));
            EmbarqueTransicaoService service = new EmbarqueTransicaoService(escrita,
                    mock(EmbarqueApplicationService.class), mock(HistoricoAlteracoesService.class));

            if (MATRIZ.contains(List.of(atual, destino))) {
                service.transicionar(EMB, destino);
            } else {
                assertThatThrownBy(() -> service.transicionar(EMB, destino))
                        .isInstanceOfSatisfying(LogisticsException.class,
                                e -> assertThat(e.httpStatus()).isEqualTo(422));
            }
        } finally {
            OrganizationContextHolder.clear();
        }
    }
}