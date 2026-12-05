package com.eip.modules.compliance.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.eip.modules.compliance.application.LicencaApplicationService.Entrada;
import com.eip.modules.compliance.application.LicencaFiltroMotor.Filtro;
import com.eip.modules.compliance.domain.model.ComplianceException;
import com.eip.modules.compliance.domain.port.out.LicencaGestaoPort;
import com.eip.modules.compliance.domain.port.out.LicencaVerificacaoPort;
import com.eip.modules.compliance.domain.port.out.SequenciaLicencaPort;
import com.eip.modules.compliance.domain.port.out.TimelineLicencaRepositoryPort;
import com.eip.modules.compliance.api.ExportacaoBloqueadaPort;
import com.eip.modules.customs.api.CertificadosVigentesPort;
import com.eip.modules.compliance.api.ExportacaoLeituraPort;
import com.eip.modules.reference.api.OrgaoReguladorPort;
import com.eip.modules.reference.api.OrgaoReguladorPort.Integracao;
import com.eip.modules.reference.api.OrgaoReguladorPort.Orgao;
import com.eip.platform.tenant.OrganizationContext;
import com.eip.platform.tenant.OrganizationContextHolder;
import com.eip.platform.tenant.OrganizationId;

/** Servico de licencas com portas falsas em memoria: cadastro, ciclo de vida e validacoes de 422/409. */
class LicencaApplicationServiceTest {

    private static final UUID ORG = UUID.randomUUID();
    private static final UUID USER = UUID.randomUUID();
    private static final UUID ORGAO = UUID.randomUUID();
    private static final Clock RELOGIO = Clock.fixed(Instant.parse("2025-06-15T12:00:00Z"), ZoneOffset.UTC);

    private FakeGestao gestao;
    private List<String> eventos;
    private LicencaApplicationService service;
    private boolean duplicado;

    @BeforeEach
    void preparar() {
        OrganizationContextHolder.set(OrganizationContext.authenticated(OrganizationId.of(ORG), USER));
        gestao = new FakeGestao();
        eventos = new ArrayList<>();
        duplicado = false;
        TimelineLicencaRepositoryPort timeline = vazio(TimelineLicencaRepositoryPort.class, (m, a) -> {
            if (m.equals("registrar")) {
                eventos.add((String) a[3]);
                return null;
            }
            return NAO_TRATADO;
        });
        OrgaoReguladorPort orgaos = vazio(OrgaoReguladorPort.class, (m, a) -> m.equals("porId")
                ? Optional.of(new Orgao(ORGAO, "MAPA", "Ministerio", "BR", "FEDERAL", Integracao.NENHUMA, true))
                : NAO_TRATADO);
        LicencaVerificacaoService verif = new LicencaVerificacaoService(vazio(LicencaVerificacaoPort.class, null),
                timeline, vazio(CertificadosVigentesPort.class, null), vazio(ExportacaoLeituraPort.class, null),
                orgaos);
        SequenciaLicencaPort seq = (org, ano) -> 1L;
        NumeroLicencaGenerator numeros = new NumeroLicencaGenerator(seq, RELOGIO);
        service = new LicencaApplicationService(gestao, verif, vazio(LicencaVerificacaoPort.class, null), timeline,
                numeros, orgaos, vazio(ExportacaoLeituraPort.class, null),
                vazio(ExportacaoBloqueadaPort.class, null), RELOGIO);
    }

    @AfterEach
    void limpar() {
        OrganizationContextHolder.clear();
    }

    private Entrada entrada(LocalDate emissao, LocalDate validade, Long version) {
        return new Entrada("OF-1", "EXPORTACAO", UUID.randomUUID(), UUID.randomUUID(), "us", ORGAO, emissao, validade,
                null, null, null, null, version);
    }

    private UUID criar() {
        return UUID.fromString(service.criar(entrada(LocalDate.of(2025, 1, 1), LocalDate.of(2025, 12, 31), null))
                .item().linha().id().toString());
    }

    @Test
    void criaLicencaComNumeroInternoEEventoDeCadastro() {
        var d = service.criar(entrada(LocalDate.of(2025, 1, 1), LocalDate.of(2025, 12, 31), null));
        assertThat(d.item().linha().numero()).isEqualTo("LIC-2025-00001");
        assertThat(d.item().linha().status()).isEqualTo("ATIVA");
        assertThat(d.item().linha().paisDestino()).isEqualTo("US");
        assertThat(eventos).contains("Cadastro da Licen\u00e7a");
    }

    @Test
    void validadeAnteriorAEmissaoE422NoCampoExpiryDate() {
        assertThatThrownBy(() -> service.criar(entrada(LocalDate.of(2025, 5, 1), LocalDate.of(2025, 4, 1), null)))
                .isInstanceOfSatisfying(ComplianceException.class, e -> {
                    assertThat(e.httpStatus()).isEqualTo(422);
                    assertThat(e.errors()).extracting(ComplianceException.FieldIssue::field).contains("expiryDate");
                });
    }

    @Test
    void numeroOficialDuplicadoParaOOrgaoE409() {
        duplicado = true;
        assertThatThrownBy(() -> service.criar(entrada(LocalDate.of(2025, 1, 1), LocalDate.of(2025, 12, 31), null)))
                .isInstanceOfSatisfying(ComplianceException.class, e -> assertThat(e.httpStatus()).isEqualTo(409));
    }

    @Test
    void edicaoComVersionDivergenteE409() {
        UUID id = criar();
        assertThatThrownBy(() -> service.atualizar(id,
                entrada(LocalDate.of(2025, 1, 1), LocalDate.of(2025, 12, 31), 99L)))
                .isInstanceOfSatisfying(ComplianceException.class, e -> assertThat(e.httpStatus()).isEqualTo(409));
    }

    @Test
    void renovarExigeValidadePosteriorEMantemAtivaComNovaData() {
        UUID id = criar();
        assertThatThrownBy(() -> service.renovar(id, LocalDate.of(2025, 12, 31)))
                .isInstanceOfSatisfying(ComplianceException.class, e -> assertThat(e.httpStatus()).isEqualTo(422));
        var d = service.renovar(id, LocalDate.of(2026, 12, 31));
        assertThat(d.item().linha().validade()).isEqualTo(LocalDate.of(2026, 12, 31));
        assertThat(d.item().linha().status()).isEqualTo("ATIVA");
        assertThat(eventos).contains("Renova\u00e7\u00e3o da Licen\u00e7a");
    }

    @Test
    void suspenderECancelarExigemMotivoELicencaCanceladaNaoRenova() {
        UUID id = criar();
        assertThatThrownBy(() -> service.suspender(id, " "))
                .isInstanceOfSatisfying(ComplianceException.class, e -> assertThat(e.httpStatus()).isEqualTo(422));
        assertThat(service.suspender(id, "irregularidade").item().linha().status()).isEqualTo("SUSPENSA");
        assertThat(service.cancelar(id, "encerrada").item().linha().status()).isEqualTo("CANCELADA");
        assertThatThrownBy(() -> service.renovar(id, LocalDate.of(2027, 1, 1)))
                .isInstanceOfSatisfying(ComplianceException.class, e -> assertThat(e.httpStatus()).isEqualTo(409));
        assertThatThrownBy(() -> service.cancelar(id, "de novo"))
                .isInstanceOfSatisfying(ComplianceException.class, e -> assertThat(e.httpStatus()).isEqualTo(409));
    }

    @Test
    void intervaloDeValidadeInvertidoNaListaE422() {
        Filtro f = new Filtro(null, null, null, null, null, null, LocalDate.of(2025, 2, 1), LocalDate.of(2025, 1, 1));
        assertThatThrownBy(() -> service.listar(f, 0, 20)).isInstanceOfSatisfying(ComplianceException.class,
                e -> assertThat(e.getMessage()).isEqualTo(LicencaFiltroMotor.MSG_INTERVALO));
    }

    @Test
    void licencaDeOutroTenantResolveParaNotFound() {
        assertThatThrownBy(() -> service.detalhe(UUID.randomUUID())).isInstanceOfSatisfying(ComplianceException.class,
                e -> assertThat(e.httpStatus()).isEqualTo(404));
    }

    // ------------------------------------------------------------------ falsos

    private static final Object NAO_TRATADO = new Object();

    private interface Tratador {
        Object tratar(String metodo, Object[] args);
    }

    /** Porta falsa: metodos nao tratados devolvem vazio (lista, mapa, Optional, 0, false ou null). */
    @SuppressWarnings("unchecked")
    private static <T> T vazio(Class<T> tipo, Tratador t) {
        InvocationHandler h = (proxy, m, args) -> {
            if (t != null) {
                Object r = t.tratar(m.getName(), args);
                if (r != NAO_TRATADO) {
                    return r;
                }
            }
            Class<?> r = m.getReturnType();
            if (r == List.class) {
                return List.of();
            }
            if (r == Map.class) {
                return Map.of();
            }
            if (r == Optional.class) {
                return Optional.empty();
            }
            if (r == boolean.class) {
                return false;
            }
            if (r == int.class) {
                return 0;
            }
            if (r == long.class) {
                return 0L;
            }
            return null;
        };
        return (T) Proxy.newProxyInstance(tipo.getClassLoader(), new Class<?>[] {tipo}, h);
    }

    private final class FakeGestao implements LicencaGestaoPort {

        private final Map<UUID, Linha> dados = new LinkedHashMap<>();

        @Override
        public List<Linha> listar(UUID org) {
            return new ArrayList<>(dados.values());
        }

        @Override
        public Optional<Linha> porId(UUID org, UUID id) {
            return Optional.ofNullable(dados.get(id));
        }

        @Override
        public void inserir(UUID org, UUID id, Gravacao g, UUID usuario) {
            dados.put(id, linha(id, g, g.status(), 0));
        }

        @Override
        public boolean atualizar(UUID org, UUID id, Gravacao g, long versaoEsperada, UUID usuario) {
            Linha l = dados.get(id);
            if (l == null || l.version() != versaoEsperada) {
                return false;
            }
            dados.put(id, linha(id, g, g.status(), l.version() + 1));
            return true;
        }

        @Override
        public boolean atualizarCicloDeVida(UUID org, UUID id, String status, LocalDate validade, String obs,
                long versaoEsperada, UUID usuario) {
            Linha l = dados.get(id);
            if (l == null || l.version() != versaoEsperada) {
                return false;
            }
            Gravacao g = new Gravacao(l.numero(), l.numero(), l.numeroOficial(), l.tipo(), status, l.empresaId(),
                    l.productId(), l.codigoProduto(), l.paisDestino(), l.orgaoId(), l.orgaoSigla(),
                    l.responsavelId(), l.exportId(), l.contratoId(), obs, l.emissao(),
                    validade == null ? l.validade() : validade);
            dados.put(id, linha(id, g, status, l.version() + 1));
            return true;
        }

        @Override
        public void gravarScore(UUID org, UUID id, Integer score, String risco, Instant calculadoEm) {
            Linha l = dados.get(id);
            dados.put(id, new Linha(l.id(), l.organizationId(), l.numero(), l.numeroOficial(), l.tipo(), l.status(),
                    l.empresaId(), l.empresaNome(), l.productId(), l.produtoNome(), l.codigoProduto(),
                    l.paisDestino(), l.paisNome(), l.orgaoId(), l.orgaoSigla(), l.responsavelId(),
                    l.responsavelNome(), l.exportId(), l.exportReferencia(), l.contratoId(), l.observacoes(),
                    l.emissao(), l.validade(), score, calculadoEm, risco, l.statusOficial(),
                    l.statusOficialFonte(), l.statusOficialAmbiente(), l.statusOficialConsultadoEm(), l.version()));
        }

        @Override
        public void gravarStatusOficial(UUID org, UUID id, String status, String fonte, String ambiente,
                Instant consultadoEm) {
        }

        @Override
        public boolean numeroOficialExiste(UUID org, UUID orgaoId, String numeroOficial, UUID excetoId) {
            return duplicado;
        }

        @Override
        public Map<UUID, List<com.eip.modules.compliance.domain.motor.MotorCompliance.Verificacao>>
                verificacoesRecentes(UUID org) {
            return Map.of();
        }

        @Override
        public List<Linha> porExportacao(UUID org, UUID exportId) {
            return List.of();
        }

        @Override
        public Optional<Produto> produto(UUID org, UUID productId) {
            return Optional.of(new Produto(productId, "Soja", "12019000"));
        }

        @Override
        public boolean existe(UUID org, TipoOpcao tipo, UUID id) {
            return true;
        }

        @Override
        public List<Opcao> opcoes(UUID org, TipoOpcao tipo) {
            return List.of();
        }

        private Linha linha(UUID id, Gravacao g, String status, long version) {
            return new Linha(id, ORG, g.numero(), g.numeroOficial(), g.tipo(), status, g.empresaId(), "Empresa",
                    g.productId(), "Soja", g.codigoProduto(), g.paisDestino(), "Estados Unidos", g.orgaoId(),
                    g.orgaoSigla(), g.responsavelId(), null, g.exportId(), null, g.contratoId(), g.observacoes(),
                    g.emissao(), g.validade(), null, null, null, null, null, null, null, version);
        }
    }
}
