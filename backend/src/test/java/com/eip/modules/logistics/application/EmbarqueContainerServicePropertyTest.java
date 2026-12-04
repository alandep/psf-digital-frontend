package com.eip.modules.logistics.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.eip.modules.logistics.application.EmbarqueApplicationService.ContainerComando;
import com.eip.modules.logistics.domain.model.ShipmentStatus;
import com.eip.modules.logistics.domain.port.out.EmbarqueEscritaPort;
import com.eip.platform.tenant.OrganizationContext;
import com.eip.platform.tenant.OrganizationContextHolder;
import com.eip.platform.tenant.OrganizationId;

import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;

/**
 * Feature: logistica-embarques-portos-transportadoras-producao, Property 6: Ida e volta de containers do embarque.
 *
 * <p><b>Validates: Requirements 6.9</b>
 */
class EmbarqueContainerServicePropertyTest {

    private static final UUID ORG = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID USER = UUID.fromString("00000000-0000-0000-0000-0000000000aa");
    private static final UUID EMB = UUID.fromString("00000000-0000-0000-0000-0000000000bb");
    private static final String NOVO = "MSKU9070323";

    /** Escrita falsa em memoria: guarda um unico embarque. */
    static class EscritaMemoria implements EmbarqueEscritaPort {
        EmbarqueDados dados;

        @Override
        public Optional<EmbarqueDados> buscar(UUID org, UUID id) {
            return Optional.ofNullable(dados);
        }

        @Override
        public EmbarqueDados criar(UUID org, UUID userId, EmbarqueDados d) {
            dados = d;
            return d;
        }

        @Override
        public EmbarqueDados atualizar(UUID org, UUID userId, EmbarqueDados d) {
            dados = d;
            return d;
        }

        @Override
        public boolean numeroExiste(UUID org, String shipmentNumber, UUID excetoId) {
            return false;
        }

        @Override
        public int maiorSequencial(UUID org, String prefixo) {
            return 0;
        }

        @Override
        public boolean existe(UUID org, Cadastro cadastro, UUID id) {
            return true;
        }

        @Override
        public boolean temDocumentosVinculados(UUID org, UUID id) {
            return false;
        }

        @Override
        public void excluir(UUID org, UUID id) {
            dados = null;
        }
    }

    @Provide
    Arbitrary<List<EmbarqueEscritaPort.ContainerDados>> existentes() {
        Arbitrary<EmbarqueEscritaPort.ContainerDados> c = Arbitraries.strings().withCharRange('A', 'Z').ofLength(4)
                .flatMap(p -> Arbitraries.strings().numeric().ofLength(7).flatMap(n -> Arbitraries.longs()
                        .flatMap(a -> Arbitraries.longs().map(b -> new EmbarqueEscritaPort.ContainerDados(
                                new UUID(a, b), p + n, "40HC", null, null, null, null, null)))));
        return c.list().ofMaxSize(8).uniqueElements(EmbarqueEscritaPort.ContainerDados::numero)
                .uniqueElements(EmbarqueEscritaPort.ContainerDados::id);
    }

    @Property(tries = 100)
    void adicionarERemoverRestauraListaEContainerCount(@ForAll("existentes") List<EmbarqueEscritaPort.ContainerDados> lista,
            @ForAll String tipoSeed, @ForAll long idHi, @ForAll long idLo) {
        OrganizationContextHolder.set(OrganizationContext.authenticated(OrganizationId.of(ORG), USER));
        try {
            UUID novoId = new UUID(idHi, idLo);
            EscritaMemoria escrita = new EscritaMemoria();
            escrita.dados = new EmbarqueEscritaPort.EmbarqueDados(EMB, "A-1", null, UUID.randomUUID(),
                    UUID.randomUUID(), UUID.randomUUID(), BigDecimal.TEN, "MT", "FOB", "MARITIMO", null, null, null,
                    null, "FCL", UUID.randomUUID(), UUID.randomUUID(), null, null, null, null, null, null,
                    ShipmentStatus.PLANEJADO, null, null, null, "BRL", new ArrayList<>(lista), 3L);
            EmbarqueContainerService service = new EmbarqueContainerService(escrita,
                    mock(EmbarqueApplicationService.class), mock(HistoricoAlteracoesService.class));
            List<EmbarqueEscritaPort.ContainerDados> antes = List.copyOf(escrita.dados.containers());
            int contagemAntes = antes.size();
            // Evita colisao de identificador com os existentes (a propriedade vale para id novo).
            UUID idUnico = antes.stream().anyMatch(c -> novoId.equals(c.id())) ? UUID.randomUUID() : novoId;

            service.adicionar(EMB, new ContainerComando(idUnico, NOVO, "40HQ", null, null, null, null, null));
            assertThat(escrita.dados.containers()).hasSize(contagemAntes + 1);

            service.remover(EMB, idUnico);

            assertThat(escrita.dados.containers()).containsExactlyElementsOf(antes);
            assertThat(escrita.dados.containers().size()).isEqualTo(contagemAntes);
        } finally {
            OrganizationContextHolder.clear();
        }
    }
}