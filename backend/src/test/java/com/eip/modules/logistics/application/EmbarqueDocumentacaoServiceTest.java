package com.eip.modules.logistics.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.eip.modules.customs.api.CriacaoDocumentosEmbarquePort;
import com.eip.modules.customs.api.DocumentosEmbarquePort;
import com.eip.modules.customs.api.DocumentosEmbarquePort.Documento;
import com.eip.modules.customs.api.DocumentosEmbarquePort.Referencia;
import com.eip.modules.customs.api.DocumentosEmbarquePort.Tipo;
import com.eip.modules.logistics.application.EmbarqueDocumentacaoService.Resultado;
import com.eip.modules.logistics.domain.model.LogisticsException;
import com.eip.modules.logistics.domain.model.ShipmentStatus;
import com.eip.modules.logistics.domain.port.out.EmbarqueConsultaPort;
import com.eip.modules.logistics.domain.port.out.EmbarqueConsultaPort.EmbarqueLinha;
import com.eip.modules.logistics.domain.port.out.EmbarqueDocumentacaoPort;
import com.eip.modules.logistics.domain.port.out.EmbarqueDocumentacaoPort.Vinculos;
import com.eip.platform.tenant.OrganizationContext;
import com.eip.platform.tenant.OrganizationContextHolder;
import com.eip.platform.tenant.OrganizationId;

/** "Gerar Documentos" com portas falsas do Customs e do vinculo: idempotencia, omitidos e tenant. */
class EmbarqueDocumentacaoServiceTest {

    private static final UUID ORG = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID USER = UUID.fromString("00000000-0000-0000-0000-0000000000aa");
    private static final UUID EMB = UUID.randomUUID();
    private static final UUID EXP = UUID.randomUUID();
    private static final UUID IMP = UUID.randomUUID();
    private static final UUID ORIGEM = UUID.randomUUID();
    private static final UUID DESTINO = UUID.randomUUID();

    /** Customs falso: guarda o que foi criado, le de volta e conta as criacoes por tipo. */
    static class CustomsFalso implements DocumentosEmbarquePort, CriacaoDocumentosEmbarquePort {
        final Map<UUID, Documento> docs = new HashMap<>();
        final Map<Tipo, Integer> criacoes = new java.util.EnumMap<>(Tipo.class);

        private DocumentoCriado criar(Tipo tipo) {
            int n = criacoes.merge(tipo, 1, Integer::sum);
            UUID id = UUID.randomUUID();
            String numero = tipo + "-" + n;
            docs.put(id, new Documento(null, tipo, numero, "RASCUNHO"));
            return new DocumentoCriado(id, numero, "RASCUNHO");
        }

        @Override
        public DocumentoCriado criarDue(UUID org, UUID userId, DadosEmbarque d) {
            return criar(Tipo.DUE);
        }

        @Override
        public DocumentoCriado criarInvoice(UUID org, UUID userId, DadosEmbarque d, UUID dueId) {
            return criar(Tipo.INVOICE);
        }

        @Override
        public DocumentoCriado criarPackingList(UUID org, UUID userId, UUID invoiceId) {
            return criar(Tipo.PACKING_LIST);
        }

        @Override
        public DocumentoCriado criarBillOfLading(UUID org, UUID userId, DadosEmbarque d, UUID invoiceId,
                UUID dueId) {
            return criar(Tipo.BL);
        }

        @Override
        public List<Documento> consultar(UUID org, Collection<Referencia> referencias) {
            List<Documento> out = new ArrayList<>();
            for (Referencia r : referencias) {
                Documento d = docs.get(r.documentoId());
                if (d != null && d.tipo() == r.tipo()) {
                    out.add(new Documento(r.chave(), d.tipo(), d.numero(), d.status(), d.vigencia()));
                }
            }
            return out;
        }

        int total() {
            return criacoes.values().stream().mapToInt(Integer::intValue).sum();
        }
    }

    /** Vinculos falsos em memoria. */
    static class VinculosFalso implements EmbarqueDocumentacaoPort {
        Vinculos atual = new Vinculos(null, null, null, null, null, null);
        UUID plDoLadoDoDocumento;

        @Override
        public void bloquear(UUID org, UUID embarqueId) {
        }

        @Override
        public Optional<UUID> packingListDoEmbarque(UUID org, UUID embarqueId) {
            return Optional.ofNullable(plDoLadoDoDocumento);
        }

        @Override
        public Optional<UUID> billOfLadingDoEmbarque(UUID org, UUID embarqueId) {
            return Optional.empty();
        }

        @Override
        public Optional<UUID> packingListDaInvoice(UUID org, UUID invoiceId) {
            return Optional.empty();
        }

        @Override
        public void gravar(UUID org, UUID userId, UUID embarqueId, Vinculos vinculos) {
            atual = vinculos;
        }
    }

    private CustomsFalso customs;
    private VinculosFalso vinculos;
    private HistoricoAlteracoesService historico;
    private EmbarqueConsultaPort consulta;
    private EmbarqueDocumentacaoService service;
    private UUID importador = IMP;
    private String incoterm = "FOB";

    @BeforeEach
    void setUp() {
        OrganizationContextHolder.set(OrganizationContext.authenticated(OrganizationId.of(ORG), USER));
        customs = new CustomsFalso();
        vinculos = new VinculosFalso();
        historico = mock(HistoricoAlteracoesService.class);
        consulta = mock(EmbarqueConsultaPort.class);
        when(consulta.porId(eq(ORG), eq(EMB))).thenAnswer(i -> Optional.of(linha()));
        when(consulta.containersDe(eq(ORG), any())).thenReturn(Map.of());
        service = new EmbarqueDocumentacaoService(consulta, vinculos, customs, customs, historico);
    }

    @AfterEach
    void tearDown() {
        OrganizationContextHolder.clear();
    }

    private EmbarqueLinha linha() {
        Vinculos v = vinculos.atual;
        return new EmbarqueLinha(EMB, "EMB-X", null, EXP, "Exportador", importador, "Importador", null, "Soja",
                BigDecimal.TEN, "MT", incoterm, "MARITIMO", null, null, null, null, null, null,
                v.billOfLadingId(), "FCL", ORIGEM, "Santos", DESTINO, "Shanghai", null, null, null, null, null,
                null, ShipmentStatus.PLANEJADO, v.dueId(), v.reId(), v.invoiceId(), v.packingListId(),
                v.certificateId(), null, null, null, null, "BRL", null, null, null, null, 0L);
    }

    @Test
    void gerarDuasVezesNaoDuplicaNenhumDocumento() {
        Resultado primeira = service.gerar(EMB);

        assertThat(primeira.criados()).extracting(d -> d.tipo()).containsExactlyInAnyOrder(
                Tipo.DUE, Tipo.INVOICE, Tipo.PACKING_LIST, Tipo.BL);
        assertThat(primeira.reutilizados()).isEmpty();
        assertThat(primeira.omitidos()).isEmpty();
        assertThat(customs.total()).isEqualTo(4);
        assertThat(vinculos.atual.dueId()).isNotNull();
        assertThat(vinculos.atual.invoiceId()).isNotNull();
        assertThat(vinculos.atual.packingListId()).isNotNull();
        assertThat(vinculos.atual.billOfLadingId()).isNotNull();

        Resultado segunda = service.gerar(EMB);

        assertThat(segunda.criados()).isEmpty();
        assertThat(segunda.omitidos()).isEmpty();
        assertThat(segunda.reutilizados()).extracting(d -> d.id()).containsExactlyInAnyOrder(
                vinculos.atual.dueId(), vinculos.atual.invoiceId(), vinculos.atual.packingListId(),
                vinculos.atual.billOfLadingId());
        assertThat(segunda.reutilizados()).allSatisfy(d -> {
            assertThat(d.numero()).isNotBlank();
            assertThat(d.status()).isEqualTo("RASCUNHO");
        });
        assertThat(customs.total()).isEqualTo(4);
        assertThat(customs.criacoes.values()).containsOnly(1);
        // So a primeira execucao grava historico; a repeticao nao altera nada.
        verify(historico).registrar(any(), eq(EMB), eq("GERACAO_DOCUMENTOS"), any());
    }

    @Test
    void reutilizaDocumentoJaVinculadoEPreservaLigacaoExistente() {
        CriacaoDocumentosEmbarquePort.DocumentoCriado inv = customs.criarInvoice(ORG, USER, null, null);
        vinculos.atual = new Vinculos(null, null, inv.id(), null, null, null);

        Resultado r = service.gerar(EMB);

        assertThat(r.reutilizados()).extracting(d -> d.tipo()).containsExactly(Tipo.INVOICE);
        assertThat(r.reutilizados().get(0).numero()).isEqualTo(inv.numero());
        assertThat(r.criados()).extracting(d -> d.tipo()).containsExactlyInAnyOrder(
                Tipo.DUE, Tipo.PACKING_LIST, Tipo.BL);
        assertThat(customs.criacoes.get(Tipo.INVOICE)).isEqualTo(1);
        assertThat(vinculos.atual.invoiceId()).isEqualTo(inv.id());
    }

    @Test
    void reutilizaPackingListQueJaApontaParaOEmbarquePeloLadoDoDocumento() {
        CriacaoDocumentosEmbarquePort.DocumentoCriado pl = customs.criarPackingList(ORG, USER, UUID.randomUUID());
        vinculos.plDoLadoDoDocumento = pl.id();

        Resultado r = service.gerar(EMB);

        assertThat(r.reutilizados()).extracting(d -> d.tipo()).containsExactly(Tipo.PACKING_LIST);
        assertThat(customs.criacoes.get(Tipo.PACKING_LIST)).isEqualTo(1);
        assertThat(vinculos.atual.packingListId()).isEqualTo(pl.id());
    }

    @Test
    void informaOmitidosComCamposFaltantesENaoCriaNada() {
        importador = null;
        incoterm = " ";

        Resultado r = service.gerar(EMB);

        assertThat(r.criados()).isEmpty();
        assertThat(customs.total()).isZero();
        assertThat(r.omitidos()).extracting(o -> o.documento())
                .containsExactly(Tipo.DUE, Tipo.INVOICE, Tipo.PACKING_LIST, Tipo.BL);
        assertThat(r.omitidos().get(0).camposFaltantes()).containsExactly("importerId", "incoterm");
        assertThat(r.omitidos().get(1).camposFaltantes()).containsExactly("importerId", "incoterm");
        assertThat(r.omitidos().get(2).camposFaltantes()).containsExactly("invoiceId");
        assertThat(r.omitidos().get(3).camposFaltantes()).containsExactly("importerId");
        verify(historico, never()).registrar(any(), any(), any(), any());
    }

    @Test
    void vincularRejeitaDocumentoForaDoTenantComErroNoCampo() {
        UUID desconhecido = UUID.randomUUID();
        Vinculos pedido = new Vinculos(desconhecido, null, null, null, null, null);

        LogisticsException e = org.junit.jupiter.api.Assertions.assertThrows(LogisticsException.class,
                () -> service.vincular(EMB, pedido));

        assertThat(e.httpStatus()).isEqualTo(422);
        assertThat(e.errors()).extracting(LogisticsException.FieldIssue::field).containsExactly("dueId");
        assertThat(vinculos.atual.dueId()).isNull();
        verify(historico, never()).registrar(any(), any(), any(), any());
    }

    @Test
    void vincularDocumentoDoTenantGravaEDevolveNumeroEStatus() {
        CriacaoDocumentosEmbarquePort.DocumentoCriado due = customs.criarDue(ORG, USER, null);

        var visao = service.vincular(EMB, new Vinculos(due.id(), null, null, null, null, null));

        assertThat(vinculos.atual.dueId()).isEqualTo(due.id());
        assertThat(visao.documentosPresentes()).isEqualTo(1);
        assertThat(visao.documentos()).singleElement().satisfies(d -> {
            assertThat(d.tipo()).isEqualTo(Tipo.DUE);
            assertThat(d.numero()).isEqualTo(due.numero());
            assertThat(d.status()).isEqualTo("RASCUNHO");
        });
        verify(historico).registrar(any(), eq(EMB), eq("VINCULO_DOCUMENTOS"), any());
    }
}
