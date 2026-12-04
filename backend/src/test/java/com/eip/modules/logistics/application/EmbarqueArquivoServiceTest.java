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
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.support.TransactionOperations;

import com.eip.modules.ai.domain.port.in.OcrExtractionUseCase;
import com.eip.modules.ai.domain.port.in.OcrExtractionUseCase.OcrCommand;
import com.eip.modules.ai.domain.port.in.OcrExtractionUseCase.OcrExtractionView;
import com.eip.modules.document.api.StoragePort;
import com.eip.modules.logistics.application.EmbarqueArquivoService.ArquivoView;
import com.eip.modules.logistics.application.EmbarqueArquivoService.OcrView;
import com.eip.modules.logistics.domain.model.HistoricoAlteracao.Tipo;
import com.eip.modules.logistics.domain.model.LogisticsException;
import com.eip.modules.logistics.domain.model.ShipmentStatus;
import com.eip.modules.logistics.domain.port.out.EmbarqueArquivoPort;
import com.eip.modules.logistics.domain.port.out.EmbarqueEscritaPort;
import com.eip.modules.logistics.domain.port.out.EmbarqueEscritaPort.Cadastro;
import com.eip.modules.logistics.domain.port.out.EmbarqueEscritaPort.EmbarqueDados;
import com.eip.platform.tenant.OrganizationContext;
import com.eip.platform.tenant.OrganizationContextHolder;
import com.eip.platform.tenant.OrganizationId;
import com.fasterxml.jackson.databind.ObjectMapper;

class EmbarqueArquivoServiceTest {

    private static final UUID ORG = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID USER = UUID.fromString("00000000-0000-0000-0000-0000000000aa");
    private static final UUID ID = UUID.randomUUID();
    private static final UUID REF = UUID.randomUUID();
    private static final UUID NAVIO_ATUAL = UUID.randomUUID();
    private static final UUID NAVIO_NOVO = UUID.randomUUID();
    private static final byte[] PDF = "%PDF-1.4 teste".getBytes();

    private final FakeArquivoPort arquivos = new FakeArquivoPort();
    private final List<String> uploads = new ArrayList<>();
    private EmbarqueEscritaPort escrita;
    private HistoricoAlteracoesService historico;
    private OcrExtractionView ocrResposta;
    private RuntimeException ocrFalha;
    private final List<OcrCommand> ocrChamadas = new ArrayList<>();
    private EmbarqueArquivoService service;

    /** Storage falso: guarda as chaves enviadas e devolve URI deterministica. */
    private final StoragePort storageFalso = new StoragePort() {
        @Override
        public SignedUrl signedUpload(String k, String m) {
            throw new UnsupportedOperationException();
        }

        @Override
        public SignedUrl signedDownload(String k) {
            return new SignedUrl("https://signed/" + k, OffsetDateTime.now().plusMinutes(5));
        }

        @Override
        public String buildKey(UUID org, UUID documentId, String filename) {
            return "organizations/" + org + "/documents/" + documentId + "/" + filename;
        }

        @Override
        public String upload(String k, byte[] c, String m) {
            uploads.add(k);
            return "gs://bucket/" + k;
        }

        @Override
        public OptionalLong objectSize(String k) {
            return OptionalLong.empty();
        }
    };

    private final OcrExtractionUseCase ocrFalso = cmd -> {
        ocrChamadas.add(cmd);
        if (ocrFalha != null) {
            throw ocrFalha;
        }
        return ocrResposta;
    };

    @BeforeEach
    void setUp() {
        OrganizationContextHolder.set(OrganizationContext.authenticated(OrganizationId.of(ORG), USER));
        escrita = mock(EmbarqueEscritaPort.class);
        historico = mock(HistoricoAlteracoesService.class);
        EmbarqueApplicationService app = mock(EmbarqueApplicationService.class);
        service = new EmbarqueArquivoService(arquivos, escrita, app, historico, storageFalso, ocrFalso,
                new ObjectMapper(), TransactionOperations.withoutTransaction());
        when(escrita.buscar(ORG, ID)).thenReturn(Optional.of(dados(BigDecimal.TEN, "MT", "FOB")));
        when(escrita.existe(eq(ORG), any(), any())).thenReturn(true);
        when(escrita.atualizar(eq(ORG), eq(USER), any())).thenAnswer(i -> {
            EmbarqueDados d = i.getArgument(2);
            return new EmbarqueDados(d.id(), d.shipmentNumber(), d.contractId(), d.exporterId(), d.importerId(),
                    d.commodityId(), d.quantity(), d.unit(), d.incoterm(), d.transportMode(), d.vesselId(),
                    d.shippingCompanyId(), d.bookingNumber(), d.billOfLadingId(), d.freightType(),
                    d.portOriginId(), d.portDestinationId(), d.transshipmentPortId(), d.routeDescription(),
                    d.etd(), d.eta(), d.ata(), d.trackingUrl(), d.status(), d.freightCost(), d.insuranceCost(),
                    d.portCharges(), d.currency(), d.containers(), d.version() + 1);
        });
        arquivos.nomes.put(NAVIO_ATUAL, "Navio Atual");
        arquivos.nomes.put(NAVIO_NOVO, "MSC Aurora");
    }

    @AfterEach
    void tearDown() {
        OrganizationContextHolder.clear();
    }

    private static EmbarqueDados dados(BigDecimal quantidade, String unidade, String incoterm) {
        return new EmbarqueDados(ID, "EMB-1", null, REF, REF, REF, quantidade, unidade, incoterm, "MARITIMO",
                NAVIO_ATUAL, null, null, null, "FCL", REF, REF, null, null, null, null, null, null,
                ShipmentStatus.PLANEJADO, null, null, null, "USD", List.of(), 3L);
    }

    private static OcrExtractionView ocr(String kind, Map<String, Object> extraction, int score) {
        return new OcrExtractionView(kind, extraction, score, List.of(), score < 70, "mock", "m", 1);
    }

    private ArquivoView anexar(String kind) {
        return service.anexar(ID, kind, "bl.pdf", PDF);
    }

    // ---- upload ----

    @Test
    void anexaPdfComChaveDoBuildKeyERegistraHistorico() {
        ArquivoView v = anexar("BILL_OF_LADING");

        assertThat(v.mime()).isEqualTo("application/pdf");
        assertThat(uploads).hasSize(1);
        assertThat(uploads.get(0)).startsWith("organizations/" + ORG + "/documents/" + v.id() + "/");
        assertThat(arquivos.itens).containsKey(v.id());
        assertThat(arquivos.itens.get(v.id()).storageUri()).startsWith("gs://bucket/");
        verify(historico).registrar(eq(Tipo.EMBARQUE), eq(ID), eq("ANEXO_ADICIONADO"), any());
    }

    @Test
    void aliasInvoiceViraCommercialInvoice() {
        assertThat(anexar("invoice").docKind()).isEqualTo("COMMERCIAL_INVOICE");
    }

    @Test
    void rejeitaArquivoAcimaDe15MbEFormatoInvalidoNoCampoFile() {
        byte[] grande = new byte[15 * 1024 * 1024 + 1];
        System.arraycopy(PDF, 0, grande, 0, PDF.length);

        assertThatThrownBy(() -> service.anexar(ID, "OUTRO", "a.pdf", grande))
                .isInstanceOfSatisfying(LogisticsException.class, e -> {
                    assertThat(e.httpStatus()).isEqualTo(422);
                    assertThat(e.errors().get(0).field()).isEqualTo("file");
                    assertThat(e.getMessage()).contains("15 MB");
                });
        assertThatThrownBy(() -> service.anexar(ID, "OUTRO", "a.txt", "texto".getBytes()))
                .isInstanceOfSatisfying(LogisticsException.class, e -> {
                    assertThat(e.httpStatus()).isEqualTo(422);
                    assertThat(e.errors().get(0).field()).isEqualTo("file");
                    assertThat(e.getMessage()).contains("PDF, PNG ou JPEG");
                });
        assertThat(uploads).isEmpty();
    }

    @Test
    void downloadDevolveUrlAssinada() {
        ArquivoView v = anexar("OUTRO");
        assertThat(service.download(ID, v.id()).url()).startsWith("https://signed/organizations/");
    }

    // ---- OCR ----

    @Test
    void ocrDoBlSugereNavioCadastradoEViraDiscrepanciaQuandoNaoHaCorrespondencia() {
        arquivos.porNome.put("msc aurora", List.of(NAVIO_NOVO));
        ArquivoView v = anexar("BILL_OF_LADING");
        Map<String, Object> ex = new HashMap<>();
        ex.put("vessel", "MSC Aurora");
        ex.put("portLoading", "Porto Inexistente");
        ocrResposta = ocr("BILL_OF_LADING", ex, 90);

        OcrView r = service.extrair(ID, v.id());

        assertThat(r.ocrDisponivel()).isTrue();
        assertThat(r.sugestoes()).hasSize(1);
        assertThat(r.sugestoes().get(0).campo()).isEqualTo("vesselId");
        assertThat(r.sugestoes().get(0).valorAtual()).isEqualTo("Navio Atual");
        assertThat(r.sugestoes().get(0).valorSugerido()).isEqualTo("MSC Aurora");
        assertThat(r.sugestoes().get(0).confianca()).isEqualTo(0.9);
        assertThat(r.discrepancias()).anyMatch(d -> d.contains("Porto Inexistente") && d.contains("sem correspond"));
        assertThat(ocrChamadas.get(0).docKind()).isEqualTo("BILL_OF_LADING");
        assertThat(ocrChamadas.get(0).storageKey()).startsWith("gs://bucket/");
        // Extrair nao altera o embarque.
        verify(escrita, never()).atualizar(any(), any(), any());
    }

    @Test
    void falhaDeOcrMantemOArquivoEInformaACausa() {
        ArquivoView v = anexar("BILL_OF_LADING");
        ocrFalha = new IllegalStateException("Franquia de IA esgotada.");

        OcrView r = service.extrair(ID, v.id());

        assertThat(r.ocrDisponivel()).isFalse();
        assertThat(r.sugestoes()).isEmpty();
        assertThat(r.discrepancias().get(0)).contains("Franquia de IA esgotada.").contains("arquivo foi mantido");
        assertThat(arquivos.itens).containsKey(v.id());
    }

    @Test
    void packingListSugereQuantidadeNaUnidadeDoEmbarque() {
        ArquivoView v = anexar("PACKING_LIST");
        ocrResposta = ocr("PACKING_LIST", Map.of("totalNetWeightKg", 25000), 80);

        OcrView r = service.extrair(ID, v.id());

        assertThat(r.sugestoes()).singleElement().satisfies(s -> {
            assertThat(s.campo()).isEqualTo("quantity");
            assertThat(s.valorSugerido()).isEqualTo("25");
        });
    }

    @Test
    void docKindOutroNaoTemOcr() {
        ArquivoView v = anexar("OUTRO");
        assertThatThrownBy(() -> service.extrair(ID, v.id())).isInstanceOf(LogisticsException.class);
        assertThat(ocrChamadas).isEmpty();
    }

    // ---- aplicar ----

    @Test
    void aplicaSomenteOsCamposAceitosERegistraHistorico() {
        arquivos.porNome.put("msc aurora", List.of(NAVIO_NOVO));
        ArquivoView v = anexar("COMMERCIAL_INVOICE");
        Map<String, Object> ex = new HashMap<>();
        ex.put("incoterm", "cif");
        ex.put("currency", "EUR");
        ocrResposta = ocr("COMMERCIAL_INVOICE", ex, 95);
        assertThat(service.extrair(ID, v.id()).sugestoes()).hasSize(2);

        service.aplicarOcr(ID, v.id(), List.of("incoterm"));

        ArgumentCaptor<EmbarqueDados> gravado = ArgumentCaptor.forClass(EmbarqueDados.class);
        verify(escrita).atualizar(eq(ORG), eq(USER), gravado.capture());
        assertThat(gravado.getValue().incoterm()).isEqualTo("CIF");
        assertThat(gravado.getValue().currency()).isEqualTo("USD");
        verify(historico).registrar(eq(Tipo.EMBARQUE), eq(ID), eq("OCR_APLICADO"), any());
        // A sugestao nao aceita continua pendente; a aceita nao pode ser reaplicada.
        assertThat(arquivos.itens.get(v.id()).ocrJson()).contains("currency").contains("aplicadas");
        assertThatThrownBy(() -> service.aplicarOcr(ID, v.id(), List.of("incoterm")))
                .isInstanceOf(LogisticsException.class);
    }

    @Test
    void aplicarSemCamposOuSemSugestoesDa422() {
        ArquivoView v = anexar("BILL_OF_LADING");

        assertThatThrownBy(() -> service.aplicarOcr(ID, v.id(), List.of()))
                .isInstanceOfSatisfying(LogisticsException.class, e -> assertThat(e.httpStatus()).isEqualTo(422));
        assertThatThrownBy(() -> service.aplicarOcr(ID, v.id(), List.of("vesselId")))
                .isInstanceOfSatisfying(LogisticsException.class, e -> assertThat(e.httpStatus()).isEqualTo(422));
        verify(escrita, never()).atualizar(any(), any(), any());
    }

    // ---- porta falsa em memoria ----

    private static final class FakeArquivoPort implements EmbarqueArquivoPort {
        final Map<UUID, Arquivo> itens = new HashMap<>();
        final Map<UUID, String> nomes = new HashMap<>();
        final Map<String, List<UUID>> porNome = new HashMap<>();

        @Override
        public void inserir(Arquivo a) {
            itens.put(a.id(), a);
        }

        @Override
        public List<Arquivo> listar(UUID org, UUID embarqueId) {
            return new ArrayList<>(itens.values());
        }

        @Override
        public Optional<Arquivo> buscar(UUID org, UUID embarqueId, UUID arquivoId) {
            return Optional.ofNullable(itens.get(arquivoId));
        }

        @Override
        public void atualizarOcr(UUID org, UUID arquivoId, String ocrJson) {
            Arquivo a = itens.get(arquivoId);
            itens.put(arquivoId, new Arquivo(a.id(), a.embarqueId(), a.organizationId(), a.docKind(),
                    a.fileName(), a.mime(), a.sizeBytes(), a.storageKey(), a.storageUri(), ocrJson,
                    a.uploadedBy(), a.uploadedAt()));
        }

        @Override
        public List<UUID> idsPorNome(UUID org, Cadastro cadastro, String nome) {
            return porNome.getOrDefault(nome.trim().toLowerCase(), List.of());
        }

        @Override
        public Optional<String> nomeDe(UUID org, Cadastro cadastro, UUID id) {
            return Optional.ofNullable(nomes.get(id));
        }
    }
}
