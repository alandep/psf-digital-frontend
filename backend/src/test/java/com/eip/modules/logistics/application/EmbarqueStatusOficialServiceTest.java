package com.eip.modules.logistics.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.eip.modules.customs.api.DocumentosEmbarquePort;
import com.eip.modules.customs.api.DocumentosEmbarquePort.Documento;
import com.eip.modules.integration.api.DueLookupApi;
import com.eip.modules.integration.api.DueLookupApi.LookupException;
import com.eip.modules.integration.api.DueLookupApi.LookupResult;
import com.eip.modules.integration.api.LpcoLookupApi;
import com.eip.modules.integration.api.PtaxLookupApi;
import com.eip.modules.integration.api.PtaxLookupApi.Cotacao;
import com.eip.modules.logistics.application.EmbarqueStatusOficialService.Item;
import com.eip.modules.logistics.application.EmbarqueStatusOficialService.Visao;
import com.eip.modules.logistics.domain.model.ShipmentStatus;
import com.eip.modules.logistics.domain.port.out.EmbarqueConsultaPort;
import com.eip.modules.logistics.domain.port.out.EmbarqueConsultaPort.EmbarqueLinha;
import com.eip.modules.logistics.domain.port.out.EmbarqueStatusOficialCachePort;
import com.eip.platform.tenant.OrganizationContext;
import com.eip.platform.tenant.OrganizationContextHolder;
import com.eip.platform.tenant.OrganizationId;
import com.fasterxml.jackson.databind.ObjectMapper;

class EmbarqueStatusOficialServiceTest {

    private static final UUID ORG = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID USER = UUID.fromString("00000000-0000-0000-0000-0000000000aa");
    private static final UUID ID = UUID.randomUUID();
    private static final UUID DUE_ID = UUID.randomUUID();
    private static final String DUE_JSON = "{\"situacao\":\"DESEMBARACADA\",\"itens\":[{\"tratamentosAdministrativos\":"
            + "[{\"numeroLpco\":\"E2600000123\"}]}]}";
    private static final String LPCO_JSON = "{\"situacao\":\"DEFERIDO\"}";

    /** Relogio controlado pelo teste. */
    private static final class RelogioFalso extends Clock {
        Instant agora = Instant.parse("2026-01-10T12:00:00Z");

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return agora;
        }
    }

    private final RelogioFalso clock = new RelogioFalso();
    private final Map<String, EmbarqueStatusOficialCachePort.Entrada> armazem = new HashMap<>();
    private int chamadasDue;
    private int chamadasLpco;
    private int chamadasPtax;
    private RuntimeException falhaDue;
    private RuntimeException falhaLpco;
    private String dueJson = DUE_JSON;
    private Optional<Cotacao> cotacao = Optional.of(
            new Cotacao("USD", LocalDate.of(2026, 1, 10), LocalDate.of(2026, 1, 9), new BigDecimal("5.1234")));
    private String moedaConsultada;

    private final EmbarqueStatusOficialCachePort cache = new EmbarqueStatusOficialCachePort() {
        @Override
        public Optional<Entrada> buscar(UUID org, UUID embarqueId, String kind) {
            return Optional.ofNullable(armazem.get(org + "/" + embarqueId + "/" + kind));
        }

        @Override
        public void gravar(UUID org, UUID embarqueId, String kind, Entrada entrada) {
            armazem.put(org + "/" + embarqueId + "/" + kind, entrada);
        }
    };

    private final DueLookupApi dueFalsa = (org, user, ip, numero) -> {
        chamadasDue++;
        if (falhaDue != null) {
            throw falhaDue;
        }
        return new LookupResult(200, clock.instant(), "VALIDATION", dueJson);
    };

    private final LpcoLookupApi lpcoFalsa = (org, user, ip, numero) -> {
        chamadasLpco++;
        if (falhaLpco != null) {
            throw falhaLpco;
        }
        return new LookupResult(200, clock.instant(), "VALIDATION", LPCO_JSON);
    };

    private final PtaxLookupApi ptaxFalsa = (moeda, data) -> {
        chamadasPtax++;
        moedaConsultada = moeda;
        return cotacao;
    };

    private final DocumentosEmbarquePort documentos = (org, refs) -> refs.stream()
            .map(r -> new Documento(r.chave(), r.tipo(), "26BR0000012345-6", "REGISTRADA")).toList();

    private EmbarqueStatusOficialService service;

    @BeforeEach
    void setUp() {
        OrganizationContextHolder.set(OrganizationContext.authenticated(OrganizationId.of(ORG), USER));
        service = novoServico(DUE_ID, "USD");
    }

    @AfterEach
    void tearDown() {
        OrganizationContextHolder.clear();
    }

    private EmbarqueStatusOficialService novoServico(UUID dueId, String moeda) {
        EmbarqueConsultaPort consulta = new EmbarqueConsultaPort() {
            @Override
            public Optional<EmbarqueLinha> porId(UUID org, UUID id) {
                return Optional.of(linha(dueId, moeda));
            }

            @Override
            public List<EmbarqueLinha> buscar(UUID org, FiltroBase filtro) {
                throw new UnsupportedOperationException();
            }

            @Override
            public Map<UUID, List<ContainerLinha>> containersDe(UUID org, java.util.Collection<UUID> ids) {
                throw new UnsupportedOperationException();
            }

            @Override
            public Map<UUID, Double> taxaAtrasoPorTransportadora(UUID org) {
                throw new UnsupportedOperationException();
            }

            @Override
            public Map<UUID, Double> taxaAtrasoPorPortoDestino(UUID org) {
                throw new UnsupportedOperationException();
            }

            @Override
            public List<Opcao> clientes(UUID org) {
                throw new UnsupportedOperationException();
            }

            @Override
            public List<Opcao> commodities(UUID org) {
                throw new UnsupportedOperationException();
            }

            @Override
            public List<Opcao> portos(UUID org) {
                throw new UnsupportedOperationException();
            }

            @Override
            public List<Opcao> navios(UUID org) {
                throw new UnsupportedOperationException();
            }

            @Override
            public List<Opcao> transportadoras(UUID org) {
                throw new UnsupportedOperationException();
            }

            @Override
            public List<Opcao> contratos(UUID org) {
                throw new UnsupportedOperationException();
            }
        };
        return new EmbarqueStatusOficialService(consulta, documentos, dueFalsa, lpcoFalsa, ptaxFalsa, cache,
                new ObjectMapper(), clock);
    }

    private static EmbarqueLinha linha(UUID dueId, String moeda) {
        return new EmbarqueLinha(ID, "EMB-1", null, null, null, null, null, null, null, null, null, null, null,
                null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null,
                null, null, ShipmentStatus.PLANEJADO, dueId, null, null, null, null, null, null, null, null,
                moeda, null, null, null, null, 0L);
    }

    private static Item item(Visao v, String kind) {
        return v.itens().stream().filter(i -> i.kind().equals(kind)).findFirst().orElseThrow();
    }

    @Test
    void primeiraConsultaLeOsTresOrgaosEDerivaVigiagroELiberacao() {
        Visao v = service.consultar(ID);

        assertThat(v.itens()).extracting(Item::kind).containsExactly("DUE", "LPCO", "PTAX");
        assertThat(item(v, "DUE").source()).isEqualTo("Siscomex");
        assertThat(item(v, "DUE").status()).isEqualTo("DESEMBARACADA");
        assertThat(item(v, "LPCO").source()).isEqualTo("MAPA");
        assertThat(item(v, "PTAX").source()).isEqualTo("BACEN");
        assertThat(item(v, "PTAX").status()).isEqualTo("USD 5.1234 (2026-01-09)");
        assertThat(v.itens()).allSatisfy(i -> {
            assertThat(i.estado()).isEqualTo("OK");
            assertThat(i.cached()).isFalse();
            assertThat(i.queriedAt()).isEqualTo(clock.agora);
        });
        assertThat(v.statusVigiagro()).isEqualTo("DEFERIDO");
        assertThat(v.liberacaoMapa()).isEqualTo("LIBERADO");
    }

    @Test
    void duasChamadasDentroDeCincoMinutosReaproveitamOCache() {
        service.consultar(ID);
        clock.agora = clock.agora.plus(Duration.ofMinutes(4)).plusSeconds(59);
        Visao v = service.consultar(ID);

        assertThat(chamadasDue).isEqualTo(1);
        assertThat(chamadasLpco).isEqualTo(1);
        assertThat(chamadasPtax).isEqualTo(1);
        assertThat(v.itens()).allSatisfy(i -> assertThat(i.cached()).isTrue());
        assertThat(item(v, "DUE").queriedAt()).isEqualTo(Instant.parse("2026-01-10T12:00:00Z"));
        assertThat(v.liberacaoMapa()).isEqualTo("LIBERADO");
    }

    @Test
    void aposCincoMinutosConsultaDeNovo() {
        service.consultar(ID);
        clock.agora = clock.agora.plus(Duration.ofMinutes(5));
        Visao v = service.consultar(ID);

        assertThat(chamadasDue).isEqualTo(2);
        assertThat(chamadasLpco).isEqualTo(2);
        assertThat(chamadasPtax).isEqualTo(2);
        assertThat(item(v, "DUE").cached()).isFalse();
        assertThat(item(v, "DUE").queriedAt()).isEqualTo(clock.agora);
    }

    @Test
    void falhaPreservaOUltimoStatusComSuaData() {
        service.consultar(ID);
        Instant primeira = clock.agora;
        clock.agora = clock.agora.plus(Duration.ofMinutes(10));
        falhaDue = new LookupException("UNAVAILABLE", 503, "O Portal \u00danico est\u00e1 indispon\u00edvel.");

        Visao v = service.consultar(ID);

        Item due = item(v, "DUE");
        assertThat(due.estado()).isEqualTo("ERRO");
        assertThat(due.codigoErro()).isEqualTo("UNAVAILABLE");
        assertThat(due.status()).isEqualTo("DESEMBARACADA");
        assertThat(due.queriedAt()).isEqualTo(primeira);
        assertThat(due.cached()).isTrue();
        assertThat(item(v, "LPCO").estado()).isEqualTo("OK");
    }

    @Test
    void falhaNaoEFicaEmCacheComoSucesso() {
        falhaDue = new LookupException("UNAVAILABLE", 503, "x");
        service.consultar(ID);
        service.consultar(ID);

        assertThat(chamadasDue).isEqualTo(2);
    }

    @Test
    void credencialAusenteViraNaoConfiguradoSemStatus() {
        falhaDue = new LookupException("NOT_CONFIGURED", 409, "Cadastre as chaves de acesso do Portal \u00danico.");

        Visao v = service.consultar(ID);

        Item due = item(v, "DUE");
        assertThat(due.estado()).isEqualTo("NAO_CONFIGURADO");
        assertThat(due.status()).isNull();
        assertThat(due.codigoErro()).isEqualTo("NOT_CONFIGURED");
        assertThat(v.itens()).extracting(Item::kind).containsExactly("DUE", "PTAX");
        assertThat(chamadasLpco).isZero();
        assertThat(v.statusVigiagro()).isNull();
    }

    @Test
    void erroInesperadoDevolveCodigoGenericoSemMensagemDoOrgao() {
        falhaDue = new IllegalStateException("client-secret=abc123");

        Item due = item(service.consultar(ID), "DUE");

        assertThat(due.estado()).isEqualTo("ERRO");
        assertThat(due.codigoErro()).isEqualTo("ERRO_REGULATORIO");
        assertThat(due.toString()).doesNotContain("abc123");
    }

    @Test
    void lpcoComFalhaPreservaUltimoStatusEMantemLiberacao() {
        service.consultar(ID);
        clock.agora = clock.agora.plus(Duration.ofMinutes(6));
        falhaLpco = new LookupException("RATE_LIMITED", 429, "limite");

        Visao v = service.consultar(ID);

        assertThat(item(v, "LPCO").estado()).isEqualTo("ERRO");
        assertThat(item(v, "LPCO").codigoErro()).isEqualTo("RATE_LIMITED");
        assertThat(item(v, "LPCO").status()).isEqualTo("DEFERIDO");
        assertThat(v.liberacaoMapa()).isEqualTo("LIBERADO");
    }

    @Test
    void semDueSoPtaxEIndisponivelViraErroPtax() {
        service = novoServico(null, "EUR");
        cotacao = Optional.empty();

        Visao v = service.consultar(ID);

        assertThat(v.itens()).hasSize(1);
        Item ptax = item(v, "PTAX");
        assertThat(ptax.estado()).isEqualTo("ERRO");
        assertThat(ptax.codigoErro()).isEqualTo("PTAX_INDISPONIVEL");
        assertThat(moedaConsultada).isEqualTo("EUR");
        assertThat(chamadasDue).isZero();
    }

    @Test
    void dueSemLpcoNaoConsultaLpco() {
        dueJson = "{\"situacao\":\"REGISTRADA\"}";

        Visao v = service.consultar(ID);

        assertThat(v.itens()).extracting(Item::kind).containsExactly("DUE", "PTAX");
        assertThat(chamadasLpco).isZero();
        assertThat(v.liberacaoMapa()).isNull();
    }

    @Test
    void liberacaoDerivadaDaSituacaoDoLpco() {
        assertThat(EmbarqueStatusOficialService.liberacao("INDEFERIDO")).isEqualTo("NAO_LIBERADO");
        assertThat(EmbarqueStatusOficialService.liberacao("Deferido")).isEqualTo("LIBERADO");
        assertThat(EmbarqueStatusOficialService.liberacao("EM_ANALISE")).isEqualTo("PENDENTE");
    }
}
