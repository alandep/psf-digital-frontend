package com.eip.modules.logistics.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.eip.modules.logistics.api.MotorIndicadoresService;
import com.eip.modules.logistics.application.NavioCadastroService.Comando;
import com.eip.modules.logistics.domain.model.HistoricoAlteracao;
import com.eip.modules.logistics.domain.model.HistoricoAlteracao.Pagina;
import com.eip.modules.logistics.domain.model.HistoricoAlteracao.Tipo;
import com.eip.modules.logistics.domain.model.LogisticsException;
import com.eip.modules.logistics.domain.model.NavioTipo;
import com.eip.modules.logistics.domain.model.UnidadeCapacidade;
import com.eip.modules.logistics.domain.port.out.HistoricoAlteracoesRepository;
import com.eip.modules.logistics.domain.port.out.NavioPort;
import com.eip.platform.tenant.OrganizationContext;
import com.eip.platform.tenant.OrganizationContextHolder;
import com.eip.platform.tenant.OrganizationId;
import com.fasterxml.jackson.databind.ObjectMapper;

class NavioCadastroServiceTest {

    private static final UUID ORG = UUID.fromString("00000000-0000-0000-0000-0000000000a1");
    private static final UUID USER = UUID.fromString("00000000-0000-0000-0000-0000000000b1");
    private static final UUID OPERADOR = UUID.fromString("00000000-0000-0000-0000-0000000000c1");
    private static final String IMO_A = "9074729";
    private static final String IMO_B = "1234567".substring(0, 6) + com.eip.modules.logistics.domain.model.ImoValidator
            .checkDigit("123456");

    private final FakeNavios navios = new FakeNavios();
    private final List<HistoricoAlteracao> historicos = new ArrayList<>();
    private NavioCadastroService service;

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
        HistoricoAlteracoesService historico = new HistoricoAlteracoesService(repo, (o, a, ac, t, i) -> { },
                new ObjectMapper());
        service = new NavioCadastroService(navios, new MotorIndicadoresService(), historico);
    }

    @AfterEach
    void tearDown() {
        OrganizationContextHolder.clear();
    }

    private static Comando comando(String imo, BigDecimal capacidade, Long version) {
        return new Comando("MV Aurora", imo, "br", NavioTipo.BULK_CARRIER, capacidade, UnidadeCapacidade.DWT,
                OPERADOR.toString(), "V-01", version, null, null, null, null, null, null, null);
    }

    @Test
    void imoComDigitoVerificadorErradoEh422NoCampoImoNumber() {
        assertThatThrownBy(() -> service.criar(comando("9074728", BigDecimal.TEN, null)))
                .isInstanceOfSatisfying(LogisticsException.class, e -> {
                    assertThat(e.httpStatus()).isEqualTo(422);
                    assertThat(e.errors()).anySatisfy(i -> {
                        assertThat(i.field()).isEqualTo("imoNumber");
                        assertThat(i.message()).isEqualTo("IMO inválido");
                    });
                });
        assertThat(navios.rows).isEmpty();
    }

    @Test
    void capacidadeMenorOuIgualAZeroEh422NoCampoCapacity() {
        assertThatThrownBy(() -> service.criar(comando(IMO_A, BigDecimal.ZERO, null)))
                .isInstanceOfSatisfying(LogisticsException.class, e -> {
                    assertThat(e.httpStatus()).isEqualTo(422);
                    assertThat(e.errors()).extracting(i -> i.field()).contains("capacity");
                });
    }

    @Test
    void criaNormalizaBandeiraEGravaHistoricoDeNavio() {
        UUID id = service.criar(comando(IMO_A, BigDecimal.TEN, null));
        assertThat(navios.rows.get(id).flagCode()).isEqualTo("BR");
        assertThat(historicos).singleElement().satisfies(h -> {
            assertThat(h.entityType()).isEqualTo(Tipo.NAVIO);
            assertThat(h.entityId()).isEqualTo(id);
            assertThat(h.action()).isEqualTo("CRIACAO");
        });
    }

    @Test
    void imoRepetidoNoTenantEh409() {
        service.criar(comando(IMO_A, BigDecimal.TEN, null));
        assertThatThrownBy(() -> service.criar(comando(IMO_A, BigDecimal.ONE, null)))
                .isInstanceOfSatisfying(LogisticsException.class, e -> {
                    assertThat(e.httpStatus()).isEqualTo(409);
                    assertThat(e.getMessage()).isEqualTo("IMO já cadastrado");
                });
    }

    @Test
    void edicaoComVersaoDivergenteEh409EComVersaoCorretaRegistraDiff() {
        UUID id = service.criar(comando(IMO_A, BigDecimal.TEN, null));
        assertThatThrownBy(() -> service.editar(id, comando(IMO_A, BigDecimal.ONE, 9L)))
                .isInstanceOfSatisfying(LogisticsException.class, e -> assertThat(e.httpStatus()).isEqualTo(409));
        service.editar(id, comando(IMO_B, BigDecimal.ONE, 0L));
        assertThat(navios.rows.get(id).version()).isEqualTo(1L);
        HistoricoAlteracao h = historicos.get(historicos.size() - 1);
        assertThat(h.action()).isEqualTo("EDICAO");
        assertThat(h.changedFieldsJson()).contains("imoNumber").contains("capacity").doesNotContain("\"name\"");
    }

    @Test
    void edicaoSemVersionEh422() {
        UUID id = service.criar(comando(IMO_A, BigDecimal.TEN, null));
        assertThatThrownBy(() -> service.editar(id, comando(IMO_A, BigDecimal.TEN, null)))
                .isInstanceOfSatisfying(LogisticsException.class, e -> assertThat(e.httpStatus()).isEqualTo(422));
    }

    /** Navio em memoria (mesmas regras de unicidade e versao do adapter JDBC). */
    private static final class FakeNavios implements NavioPort {
        final Map<UUID, NavioLinha> rows = new LinkedHashMap<>();

        @Override
        public List<NavioLinha> listar(UUID org) {
            return new ArrayList<>(rows.values());
        }

        @Override
        public Optional<NavioLinha> porId(UUID org, UUID id) {
            return Optional.ofNullable(rows.get(id));
        }

        @Override
        public boolean existeImo(UUID org, String imo, UUID excluirId) {
            return rows.values().stream().anyMatch(n -> n.imo().equals(imo) && !n.id().equals(excluirId));
        }

        @Override
        public boolean paisExiste(String alpha2) {
            return "BR".equals(alpha2);
        }

        @Override
        public boolean operadorExiste(UUID org, UUID transportadoraId) {
            return OPERADOR.equals(transportadoraId);
        }

        @Override
        public void criar(Gravar d) {
            rows.put(d.id(), linha(d, 0L));
        }

        @Override
        public void atualizar(Gravar d, long versaoEsperada) {
            NavioLinha atual = rows.get(d.id());
            if (atual == null || atual.version() != versaoEsperada) {
                throw LogisticsException.conflict("VERSION_CONFLICT", "versao");
            }
            rows.put(d.id(), linha(d, atual.version() + 1));
        }

        private static NavioLinha linha(Gravar d, long version) {
            return new NavioLinha(d.id(), d.name(), d.imo(), d.flagCode(), null, null, d.tipo(), d.capacidade(),
                    d.unidade(), d.operadorId(), null, d.proprietario(), d.anoConstrucao(), d.comprimento(),
                    d.boca(), d.calado(), d.arqueacaoBruta(), d.porteBruto(), d.numeroViagem(), version, null);
        }

        @Override
        public Map<UUID, LocalDate> etaOriginal(UUID org, Collection<UUID> ids) {
            return Map.of();
        }

        @Override
        public Map<UUID, String> nomesPortos(UUID org, Collection<UUID> ids) {
            return Map.of();
        }

        @Override
        public Map<String, String> paisPorNomeDePorto(UUID org) {
            return Map.of();
        }

        @Override
        public Map<UUID, List<ContainerVinculado>> containersPorEmbarque(UUID org, Collection<UUID> ids) {
            return Map.of();
        }
    }
}
