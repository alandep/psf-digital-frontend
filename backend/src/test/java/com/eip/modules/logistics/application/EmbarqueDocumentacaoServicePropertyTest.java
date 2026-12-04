package com.eip.modules.logistics.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.eip.modules.logistics.application.EmbarqueDocumentacaoServiceTest.CustomsFalso;
import com.eip.modules.logistics.application.EmbarqueDocumentacaoServiceTest.VinculosFalso;
import com.eip.modules.logistics.domain.model.ShipmentStatus;
import com.eip.modules.logistics.domain.port.out.EmbarqueConsultaPort;
import com.eip.modules.logistics.domain.port.out.EmbarqueConsultaPort.EmbarqueLinha;
import com.eip.modules.logistics.domain.port.out.EmbarqueDocumentacaoPort.Vinculos;
import com.eip.platform.tenant.OrganizationContext;
import com.eip.platform.tenant.OrganizationContextHolder;
import com.eip.platform.tenant.OrganizationId;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;

/**
 * Feature: logistica-embarques-portos-transportadoras-producao, Property 11: Idempotencia de "Gerar Documentos".
 *
 * <p><b>Validates: Requirements 8.8</b>
 */
class EmbarqueDocumentacaoServicePropertyTest {

    private static final UUID ORG = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID USER = UUID.fromString("00000000-0000-0000-0000-0000000000aa");
    private static final UUID EMB = UUID.fromString("00000000-0000-0000-0000-0000000000bb");

    @Property(tries = 100)
    void gerarDuasVezesProduzOMesmoConjuntoDeVinculosQueUmaVez(@ForAll boolean temImportador,
            @ForAll boolean temIncoterm, @ForAll boolean dueJaVinculada, @ForAll boolean invoiceJaVinculada) {
        OrganizationContextHolder.set(OrganizationContext.authenticated(OrganizationId.of(ORG), USER));
        try {
            CustomsFalso customs = new CustomsFalso();
            VinculosFalso vinculos = new VinculosFalso();
            UUID due = dueJaVinculada ? customs.criarDue(ORG, USER, null).id() : null;
            UUID invoice = invoiceJaVinculada ? customs.criarInvoice(ORG, USER, null, null).id() : null;
            vinculos.atual = new Vinculos(due, null, invoice, null, null, null);
            UUID importador = temImportador ? UUID.randomUUID() : null;
            String incoterm = temIncoterm ? "FOB" : null;

            EmbarqueConsultaPort consulta = mock(EmbarqueConsultaPort.class);
            when(consulta.porId(eq(ORG), eq(EMB))).thenAnswer(i -> Optional.of(linha(vinculos.atual, importador,
                    incoterm)));
            when(consulta.containersDe(eq(ORG), any())).thenReturn(Map.of());
            EmbarqueDocumentacaoService service = new EmbarqueDocumentacaoService(consulta, vinculos, customs,
                    customs, mock(HistoricoAlteracoesService.class));

            service.gerar(EMB);
            Vinculos aposUma = vinculos.atual;
            int criadosAposUma = customs.total();

            service.gerar(EMB);

            assertThat(vinculos.atual).isEqualTo(aposUma);
            assertThat(customs.total()).isEqualTo(criadosAposUma);
        } finally {
            OrganizationContextHolder.clear();
        }
    }

    private static EmbarqueLinha linha(Vinculos v, UUID importador, String incoterm) {
        return new EmbarqueLinha(EMB, "EMB-X", null, UUID.randomUUID(), "Exportador", importador, "Importador",
                null, "Soja", BigDecimal.TEN, "MT", incoterm, "MARITIMO", null, null, null, null, null, null,
                v.billOfLadingId(), "FCL", UUID.randomUUID(), "Santos", UUID.randomUUID(), "Shanghai", null, null,
                null, null, null, null, ShipmentStatus.PLANEJADO, v.dueId(), v.reId(), v.invoiceId(),
                v.packingListId(), v.certificateId(), null, null, null, null, "BRL", null, null, null, null, 0L);
    }
}