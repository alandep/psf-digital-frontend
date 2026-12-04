package com.eip.modules.logistics.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.eip.modules.logistics.application.PortoCadastroService.Comando;
import com.eip.modules.logistics.domain.model.HistoricoAlteracao;
import com.eip.modules.logistics.domain.model.HistoricoAlteracao.Pagina;
import com.eip.modules.logistics.domain.model.HistoricoAlteracao.Tipo;
import com.eip.modules.logistics.domain.model.LogisticsException;
import com.eip.modules.logistics.domain.port.out.HistoricoAlteracoesRepository;
import com.eip.modules.logistics.domain.port.out.PortoCadastroPort;
import com.eip.modules.logistics.domain.port.out.PortoConsultaPort;
import com.eip.platform.tenant.OrganizationContext;
import com.eip.platform.tenant.OrganizationContextHolder;
import com.eip.platform.tenant.OrganizationId;
import com.fasterxml.jackson.databind.ObjectMapper;

class PortoCadastroServiceTest {

    private static final UUID ORG = UUID.fromString("00000000-0000-0000-0000-0000000000a1");
    private static final UUID USER = UUID.fromString("00000000-0000-0000-0000-0000000000b1");

    private final FakeCadastro cadastro = new FakeCadastro();
    private final FakeConsulta consulta = new FakeConsulta(cadastro);
    private final List<HistoricoAlteracao> historicos = new ArrayList<>();
    private final List<String> auditoria = new ArrayList<>();
    private PortoCadastroService service;

    @BeforeEach
    void setUp() {
        OrganizationContextHolder.set(OrganizationContext.authenticated(OrganizationId.of(ORG), USER));
        HistoricoAlteracoesRepository repo = new HistoricoAlteracoesRepository() {
            @Override
            public void inserir(HistoricoAlteracao r) {
                historicos.add(r);
            }

            @Override
            public Pagina listar(UUID o, Tipo t, UUID e, int p, int s) {
                return new Pagina(List.of(), 0, p, s);
            }
        };
        HistoricoAlteracoesService historico = new HistoricoAlteracoesService(repo,
                (org, actor, action, type, id) -> auditoria.add(action + ":" + type + ":" + id),
                new ObjectMapper());
        service = new PortoCadastroService(cadastro, consulta, historico);
    }

    @AfterEach
    void tearDown() {
        OrganizationContextHolder.clear();
    }

    private static Comando comando(String ref, BigDecimal lat, BigDecimal lon, Long capacidade, Long version) {
        return new Comando(ref, "Santos", lat, lon, "MARÍTIMO", "Codesp", capacidade, "OPERACIONAL", "24h",
                10, new BigDecimal("13.5"), 1000L, 2, 3, 500, List.of("Portainer"), 800, List.of("MARITIMO"),
                List.of("DUE"), version);
    }

    private static Comando valido(Long version) {
        return comando("BRSSZ", new BigDecimal("-23.96"), new BigDecimal("-46.3"), 100L, version);
    }

    @Test
    void criaPortoComDadosDaReferenciaEGravaHistoricoEAuditoria() {
        var detalhe = service.criar(valido(null));
        assertThat(detalhe.linha().name()).isEqualTo("Santos");
        assertThat(detalhe.linha().unLocode()).isEqualTo("BRSSZ");
        assertThat(detalhe.linha().country()).isEqualTo("BR");
        assertThat(detalhe.silosCount()).isEqualTo(2);
        assertThat(detalhe.linha().dailyThroughput()).isEqualTo(800);
        assertThat(cadastro.ultimo.userId()).isEqualTo(USER);
        assertThat(historicos).hasSize(1);
        assertThat(historicos.get(0).entityType()).isEqualTo(Tipo.PORTO);
        assertThat(historicos.get(0).action()).isEqualTo("CREATE");
        assertThat(auditoria).hasSize(1);
        assertThat(auditoria.get(0)).startsWith("PORTO_CREATE:PORTO:");
    }

    @Test
    void referenciaInexistenteEh422NoCampo() {
        assertThatThrownBy(() -> service.criar(comando("XXXXX", null, null, null, null)))
                .isInstanceOfSatisfying(LogisticsException.class, e -> {
                    assertThat(e.httpStatus()).isEqualTo(422);
                    assertThat(e.errors().get(0).field()).isEqualTo("portoReferenciaId");
                });
        assertThat(historicos).isEmpty();
    }

    @Test
    void unlocodeDuplicadoNoTenantEh409() {
        service.criar(valido(null));
        assertThatThrownBy(() -> service.criar(valido(null)))
                .isInstanceOfSatisfying(LogisticsException.class, e -> {
                    assertThat(e.httpStatus()).isEqualTo(409);
                    assertThat(e.getMessage()).isEqualTo("Porto já cadastrado");
                });
        assertThat(historicos).hasSize(1);
    }

    @Test
    void latitudeLongitudeECapacidadeInvalidasSao422() {
        assertCampo(comando("BRSSZ", new BigDecimal("90.1"), null, null, null), "latitude");
        assertCampo(comando("BRSSZ", new BigDecimal("-91"), null, null, null), "latitude");
        assertCampo(comando("BRSSZ", null, new BigDecimal("180.5"), null, null), "longitude");
        assertCampo(comando("BRSSZ", null, new BigDecimal("-181"), null, null), "longitude");
        assertCampo(comando("BRSSZ", null, null, -1L, null), "annualCapacity");
        assertThat(service.criar(comando("BRSSZ", new BigDecimal("-90"), new BigDecimal("180"), 0L, null)))
                .isNotNull();
    }

    private void assertCampo(Comando c, String campo) {
        assertThatThrownBy(() -> service.criar(c)).isInstanceOfSatisfying(LogisticsException.class, e -> {
            assertThat(e.httpStatus()).isEqualTo(422);
            assertThat(e.errors()).extracting(x -> x.field()).contains(campo);
        });
    }

    @Test
    void editarExigeVersionEDetectaDivergencia() {
        UUID id = UUID.fromString(service.criar(valido(null)).linha().id().toString());
        assertThatThrownBy(() -> service.editar(id, valido(null)))
                .isInstanceOfSatisfying(LogisticsException.class, e -> assertThat(e.httpStatus()).isEqualTo(422));
        assertThatThrownBy(() -> service.editar(id, valido(7L)))
                .isInstanceOfSatisfying(LogisticsException.class, e -> assertThat(e.httpStatus()).isEqualTo(409));
    }

    @Test
    void editarIncrementaVersionERegistraSoCamposAlterados() {
        UUID id = service.criar(valido(null)).linha().id();
        Comando alterado = new Comando("BRSSZ", "Santos", new BigDecimal("-23.96"), new BigDecimal("-46.3"),
                "MARÍTIMO", "Codesp", 100L, "CONGESTIONADO", "24h", 10, new BigDecimal("13.5"), 1000L, 2, 3,
                500, List.of("Portainer"), 800, List.of("MARITIMO"), List.of("DUE"), 0L);
        var depois = service.editar(id, alterado);
        assertThat(depois.version()).isEqualTo(1);
        assertThat(depois.linha().operationalStatus()).isEqualTo("CONGESTIONADO");
        HistoricoAlteracao h = historicos.get(1);
        assertThat(h.action()).isEqualTo("UPDATE");
        assertThat(h.changedFieldsJson()).contains("operationalStatus").doesNotContain("operator");
    }

    @Test
    void editarPortoInexistenteEh404() {
        assertThatThrownBy(() -> service.editar(UUID.randomUUID(), valido(0L)))
                .isInstanceOfSatisfying(LogisticsException.class, e -> assertThat(e.httpStatus()).isEqualTo(404));
    }

    // ---------------------------------------------------------------- portas falsas

    private static final class FakeCadastro implements PortoCadastroPort {
        final java.util.Map<UUID, Gravar> linhas = new java.util.LinkedHashMap<>();
        final java.util.Map<UUID, Long> versoes = new java.util.HashMap<>();
        Gravar ultimo;

        @Override
        public Optional<Referencia> referencia(String codigo) {
            return "BRSSZ".equals(codigo) ? Optional.of(new Referencia("BRSSZ", "Santos", "BR")) : Optional.empty();
        }

        @Override
        public boolean existeUnlocode(UUID org, String unlocode, UUID excluirId) {
            return linhas.values().stream().anyMatch(g -> g.organizationId().equals(org)
                    && g.ref().codigo().equals(unlocode) && !g.id().equals(excluirId));
        }

        @Override
        public void criar(Gravar d) {
            linhas.put(d.id(), d);
            versoes.put(d.id(), 0L);
            ultimo = d;
        }

        @Override
        public void atualizar(Gravar d, long versaoEsperada) {
            linhas.put(d.id(), d);
            versoes.merge(d.id(), 1L, Long::sum);
            ultimo = d;
        }
    }

    private static final class FakeConsulta implements PortoConsultaPort {
        private final FakeCadastro c;

        FakeConsulta(FakeCadastro c) {
            this.c = c;
        }

        @Override
        public Optional<PortoCadastro> cadastro(UUID org, UUID id) {
            PortoCadastroPort.Gravar g = c.linhas.get(id);
            if (g == null) {
                return Optional.empty();
            }
            PortoLinha l = new PortoLinha(id, g.ref().codigo(), g.ref().nome(), g.ref().codigo(),
                    g.ref().pais(), g.city(), g.latitude(), g.longitude(), g.portType(), g.operator(),
                    g.annualCapacity(), g.operationalStatus(), g.operatingHours(), g.berthCount(), g.maxDraft(),
                    g.storageCapacity(), g.containerYardCapacity(), g.dailyThroughput(),
                    g.supportedModals().size(), g.customsServices().size(), Instant.now());
            return Optional.of(new PortoCadastro(l, g.siloCount(), g.warehouseCount(), g.equipment(),
                    g.supportedModals(), g.customsServices(), c.versoes.get(id)));
        }

        @Override
        public List<PortoLinha> portos(UUID org) {
            return List.of();
        }

        @Override
        public List<EmbarqueDoPortoLinha> embarquesDoPorto(UUID org, UUID portoId) {
            return List.of();
        }

        @Override
        public List<EmbarquePortoLinha> embarquesComPorto(UUID org) {
            return List.of();
        }
    }
}
