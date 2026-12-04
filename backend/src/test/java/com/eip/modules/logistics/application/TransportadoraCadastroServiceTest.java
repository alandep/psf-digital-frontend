package com.eip.modules.logistics.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.eip.modules.logistics.domain.model.HistoricoAlteracao.Tipo;
import com.eip.modules.logistics.domain.model.LogisticsException;
import com.eip.modules.logistics.domain.port.out.TransportadoraCadastroPort;
import com.eip.modules.logistics.domain.port.out.TransportadoraConsultaPort.CadastroLinha;
import com.eip.platform.tenant.OrganizationContext;
import com.eip.platform.tenant.OrganizationContextHolder;
import com.eip.platform.tenant.OrganizationId;

class TransportadoraCadastroServiceTest {

    private static final UUID ORG = UUID.randomUUID();
    private static final UUID USER = UUID.randomUUID();
    private static final String CNPJ_OK = "11222333000181";

    /** In-memory port keyed by id. */
    private static final class FakePort implements TransportadoraCadastroPort {
        final Map<UUID, CadastroLinha> rows = new HashMap<>();
        UUID lastUser;

        @Override
        public Optional<CadastroLinha> buscar(UUID org, UUID id) {
            return Optional.ofNullable(rows.get(id));
        }

        @Override
        public boolean cnpjExiste(UUID org, String cnpj, UUID excetoId) {
            return rows.values().stream().anyMatch(r -> r.cnpj().equals(cnpj) && !r.id().equals(excetoId));
        }

        @Override
        public CadastroLinha criar(UUID org, UUID userId, Dados d) {
            lastUser = userId;
            CadastroLinha l = linha(UUID.randomUUID(), d, 0);
            rows.put(l.id(), l);
            return l;
        }

        @Override
        public CadastroLinha atualizar(UUID org, UUID id, UUID userId, long v, Dados d) {
            lastUser = userId;
            CadastroLinha l = linha(id, d, v + 1);
            rows.put(id, l);
            return l;
        }

        private static CadastroLinha linha(UUID id, Dados d, long version) {
            return new CadastroLinha(id, d.razaoSocial(), d.nomeFantasia(), d.cnpj(), d.modalPrincipal(),
                    d.country(), d.state(), d.city(), d.address(), d.commercialContact(), d.phone(),
                    d.email(), d.website(), d.status(), Instant.now(), Instant.now(), version);
        }
    }

    private FakePort port;
    private HistoricoAlteracoesService historico;
    private TransportadoraCadastroService service;

    @BeforeEach
    void setUp() {
        OrganizationContextHolder.set(OrganizationContext.authenticated(OrganizationId.of(ORG), USER));
        port = new FakePort();
        historico = mock(HistoricoAlteracoesService.class);
        service = new TransportadoraCadastroService(port, historico);
    }

    @AfterEach
    void tearDown() {
        OrganizationContextHolder.clear();
    }

    private static TransportadoraCadastroService.Comando cmd(String cnpj, Long version) {
        return new TransportadoraCadastroService.Comando("Alfa Transportes", "Alfa", cnpj, "RODOVIÁRIO", "BR",
                "SP", "Santos", null, "Ana", "(13) 99999-8888", "ops@alfa.com.br", "https://alfa.com.br",
                "ATIVA", version);
    }

    private static List<String> campos(LogisticsException e) {
        return e.errors().stream().map(LogisticsException.FieldIssue::field).toList();
    }

    @Test
    void cnpjValidoComOuSemMascara() {
        assertThat(TransportadoraCadastroService.isValidCnpj("11.222.333/0001-81")).isTrue();
        assertThat(TransportadoraCadastroService.isValidCnpj(CNPJ_OK)).isTrue();
    }

    @Test
    void cnpjInvalido() {
        assertThat(TransportadoraCadastroService.isValidCnpj("11222333000182")).isFalse();
        assertThat(TransportadoraCadastroService.isValidCnpj("11111111111111")).isFalse();
        assertThat(TransportadoraCadastroService.isValidCnpj("123")).isFalse();
        assertThat(TransportadoraCadastroService.isValidCnpj(null)).isFalse();
    }

    @Test
    void criaGravandoSoDigitosEUsuarioAutenticadoEHistorico() {
        CadastroLinha c = service.criar(cmd("11.222.333/0001-81", null));

        assertThat(c.cnpj()).isEqualTo(CNPJ_OK);
        assertThat(c.phone()).isEqualTo("13999998888");
        assertThat(port.lastUser).isEqualTo(USER);
        verify(historico).registrar(eq(Tipo.TRANSPORTADORA), eq(c.id()), eq("CREATE"), any());
    }

    @Test
    void cnpjInvalidoRetorna422ComCampo() {
        assertThatThrownBy(() -> service.criar(cmd("11222333000182", null)))
                .isInstanceOfSatisfying(LogisticsException.class, e -> {
                    assertThat(e.httpStatus()).isEqualTo(422);
                    assertThat(campos(e)).containsExactly("cnpj");
                });
        verify(historico, never()).registrar(any(), any(), any(), any());
    }

    @Test
    void camposObrigatoriosEVocabularioListados() {
        var c = new TransportadoraCadastroService.Comando(" ", null, "", "BARCO", null, null, null, null,
                null, "123", "sem-arroba", "ftp://x.com", "XPTO", null);
        assertThatThrownBy(() -> service.criar(c))
                .isInstanceOfSatisfying(LogisticsException.class, e -> {
                    assertThat(e.httpStatus()).isEqualTo(422);
                    assertThat(campos(e)).containsExactlyInAnyOrder("razaoSocial", "cnpj", "modalPrincipal",
                            "country", "status", "phone", "email", "website");
                });
    }

    @Test
    void cnpjDuplicadoRetorna409() {
        service.criar(cmd(CNPJ_OK, null));
        assertThatThrownBy(() -> service.criar(cmd("11.222.333/0001-81", null)))
                .isInstanceOfSatisfying(LogisticsException.class, e -> {
                    assertThat(e.httpStatus()).isEqualTo(409);
                    assertThat(e.getMessage()).isEqualTo("CNPJ já cadastrado");
                });
    }

    @Test
    void editaComVersaoCorretaEIncrementa() {
        CadastroLinha c = service.criar(cmd(CNPJ_OK, null));
        CadastroLinha e = service.editar(c.id(), cmd(CNPJ_OK, 0L));

        assertThat(e.version()).isEqualTo(1);
        verify(historico).registrar(eq(Tipo.TRANSPORTADORA), eq(c.id()), eq("UPDATE"), any());
    }

    @Test
    void versaoDivergenteRetorna409() {
        CadastroLinha c = service.criar(cmd(CNPJ_OK, null));
        assertThatThrownBy(() -> service.editar(c.id(), cmd(CNPJ_OK, 5L)))
                .isInstanceOfSatisfying(LogisticsException.class,
                        e -> assertThat(e.httpStatus()).isEqualTo(409));
        verify(historico, never()).registrar(any(), any(), eq("UPDATE"), any());
    }

    @Test
    void editarInexistenteRetorna404() {
        assertThatThrownBy(() -> service.editar(UUID.randomUUID(), cmd(CNPJ_OK, 0L)))
                .isInstanceOfSatisfying(LogisticsException.class,
                        e -> assertThat(e.httpStatus()).isEqualTo(404));
    }
}
