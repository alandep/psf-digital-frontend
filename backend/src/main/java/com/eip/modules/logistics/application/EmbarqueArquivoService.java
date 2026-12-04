package com.eip.modules.logistics.application;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;

import com.eip.modules.ai.domain.port.in.OcrExtractionUseCase;
import com.eip.modules.ai.domain.port.in.OcrExtractionUseCase.OcrCommand;
import com.eip.modules.ai.domain.port.in.OcrExtractionUseCase.OcrExtractionView;
import com.eip.modules.document.api.StoragePort;
import com.eip.modules.logistics.application.EmbarqueQueryService.ItemLista;
import com.eip.modules.logistics.domain.model.HistoricoAlteracao.Tipo;
import com.eip.modules.logistics.domain.model.LogisticsException;
import com.eip.modules.logistics.domain.model.LogisticsException.FieldIssue;
import com.eip.modules.logistics.domain.port.out.EmbarqueArquivoPort;
import com.eip.modules.logistics.domain.port.out.EmbarqueArquivoPort.Arquivo;
import com.eip.modules.logistics.domain.port.out.EmbarqueEscritaPort;
import com.eip.modules.logistics.domain.port.out.EmbarqueEscritaPort.Cadastro;
import com.eip.modules.logistics.domain.port.out.EmbarqueEscritaPort.EmbarqueDados;
import com.eip.platform.error.ConcurrentModificationConflictException;
import com.eip.platform.tenant.OrganizationContextHolder;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import lombok.RequiredArgsConstructor;

/**
 * Anexos do embarque e OCR (docs/embarques-contract.md secoes 5.3 e 7; requisitos 8.11 e 23.x).
 *
 * <p>O binario vai para o storage com a chave de {@link StoragePort#buildKey}; PDF, PNG e JPEG de ate
 * 15 MB (422 no campo {@code file} com a causa). O OCR usa {@link OcrExtractionUseCase}, que mede cada
 * chamada na franquia de IA. As sugestoes ficam gravadas no anexo e so alteram o embarque quando o usuario
 * aceita campos explicitamente em {@link #aplicarOcr}. Nomes lidos que nao casam com exatamente um registro
 * do cadastro viram discrepancia e nunca sao gravados. Chamadas externas (storage, OCR) ficam fora das
 * transacoes de banco; falha de OCR ou franquia esgotada mantem o arquivo.
 */
@Service
@RequiredArgsConstructor
public class EmbarqueArquivoService {

    static final long MAX_BYTES = 15L * 1024 * 1024;
    static final String OUTRO = "OUTRO";
    static final String BL = "BILL_OF_LADING";
    static final String PACKING = "PACKING_LIST";
    static final String INVOICE = "COMMERCIAL_INVOICE";
    static final String CERTIFICADO = "CERTIFICADO_EXPORTACAO";
    static final Set<String> OCR_KINDS = Set.of(BL, PACKING, INVOICE, CERTIFICADO);

    private final EmbarqueArquivoPort arquivos;
    private final EmbarqueEscritaPort escrita;
    private final EmbarqueApplicationService embarqueService;
    private final HistoricoAlteracoesService historico;
    private final StoragePort storage;
    private final OcrExtractionUseCase ocr;
    private final ObjectMapper mapper;
    private final TransactionOperations tx;

    /** Metadados do anexo. */
    public record ArquivoView(UUID id, UUID embarqueId, String docKind, String fileName, String mime,
            long sizeBytes, UUID uploadedBy, OffsetDateTime uploadedAt, boolean ocrExecutado) {
    }

    /** URL assinada de curta duracao. */
    public record DownloadView(String url, OffsetDateTime expiresAt) {
    }

    /**
     * Sugestao do OCR. {@code valorAtual} e {@code valorSugerido} sao textos de exibicao (nome do cadastro nos
     * campos de referencia); {@code valorId} e o identificador gravado ao aplicar (nao vai para o cliente).
     */
    public record Sugestao(String campo, String valorAtual, String valorSugerido, double confianca,
            String valorId) {
    }

    /**
     * Resultado do OCR. {@code ocrDisponivel} e falso quando a extracao falhou (arquivo mantido); a causa
     * segue em {@code discrepancias}.
     */
    public record OcrView(UUID arquivoId, String docKind, boolean ocrDisponivel, int score, boolean needsReview,
            List<String> discrepancias, List<Sugestao> sugestoes) {
    }

    // ------------------------------------------------------------------ upload / lista / download

    public ArquivoView anexar(UUID embarqueId, String docKind, String fileName, byte[] bytes) {
        UUID org = currentOrg();
        String kind = normalizarKind(docKind);
        if (bytes == null || bytes.length == 0) {
            throw arquivoInvalido("Arquivo ausente ou vazio.");
        }
        if (bytes.length > MAX_BYTES) {
            throw arquivoInvalido("O arquivo excede o limite de 15 MB.");
        }
        String mime = detectMime(bytes);
        if (mime == null) {
            throw arquivoInvalido("Formato n\u00e3o suportado. Envie PDF, PNG ou JPEG.");
        }
        tx.executeWithoutResult(s -> exigirEmbarque(org, embarqueId));
        UUID arquivoId = UUID.randomUUID();
        String nome = safeName(fileName);
        String key = storage.buildKey(org, arquivoId, nome);
        String uri = storage.upload(key, bytes, mime);
        Arquivo novo = new Arquivo(arquivoId, embarqueId, org, kind, nome, mime, bytes.length, key, uri, null,
                currentUser(), OffsetDateTime.now());
        tx.executeWithoutResult(s -> {
            arquivos.inserir(novo);
            Map<String, Object> campos = new LinkedHashMap<>();
            campos.put("arquivoId", arquivoId.toString());
            campos.put("docKind", kind);
            campos.put("fileName", nome);
            campos.put("sizeBytes", (long) bytes.length);
            historico.registrar(Tipo.EMBARQUE, embarqueId, "ANEXO_ADICIONADO", campos);
        });
        return view(novo);
    }

    public List<ArquivoView> listar(UUID embarqueId) {
        UUID org = currentOrg();
        return tx.execute(s -> {
            exigirEmbarque(org, embarqueId);
            return arquivos.listar(org, embarqueId).stream().map(EmbarqueArquivoService::view).toList();
        });
    }

    public DownloadView download(UUID embarqueId, UUID arquivoId) {
        UUID org = currentOrg();
        Arquivo a = tx.execute(s -> exigirArquivo(org, embarqueId, arquivoId));
        StoragePort.SignedUrl url = storage.signedDownload(a.storageKey());
        return new DownloadView(url.url(), url.expiresAt());
    }

    // ------------------------------------------------------------------ OCR

    public OcrView extrair(UUID embarqueId, UUID arquivoId) {
        UUID org = currentOrg();
        record Ctx(EmbarqueDados dados, Arquivo arquivo) {
        }
        Ctx ctx = tx.execute(s -> new Ctx(exigirEmbarque(org, embarqueId), exigirArquivo(org, embarqueId, arquivoId)));
        Arquivo a = ctx.arquivo();
        if (!OCR_KINDS.contains(a.docKind())) {
            throw LogisticsException.unprocessable("VALIDATION_ERROR", "docKind",
                    "Este tipo de documento n\u00e3o tem extra\u00e7\u00e3o por OCR.");
        }
        OcrExtractionView r;
        try {
            r = ocr.extract(new OcrCommand(a.storageUri() != null ? a.storageUri() : a.storageKey(), a.mime(),
                    a.docKind()));
        } catch (RuntimeException e) {
            String causa = e.getMessage() == null || e.getMessage().isBlank() ? e.getClass().getSimpleName()
                    : e.getMessage();
            return new OcrView(arquivoId, a.docKind(), false, 0, true, List.of("Falha ao extrair o documento por OCR: "
                    + causa + " O arquivo foi mantido; tente novamente mais tarde."), List.of());
        }
        @SuppressWarnings("unchecked")
        Map<String, Object> ex = r.extraction() == null ? Map.of() : mapper.convertValue(r.extraction(), Map.class);
        List<String> discrepancias = new ArrayList<>(r.discrepancies() == null ? List.of() : r.discrepancies());
        OcrView view = tx.execute(s -> {
            List<Sugestao> sugestoes = sugerir(org, a.docKind(), ex, ctx.dados(), r.completenessScore() / 100.0,
                    discrepancias);
            OcrView v = new OcrView(arquivoId, a.docKind(), true, r.completenessScore(), r.needsReview(),
                    List.copyOf(discrepancias), List.copyOf(sugestoes));
            arquivos.atualizarOcr(org, arquivoId, toJson(v, r));
            return v;
        });
        return view;
    }

    /**
     * Aplica ao embarque somente os campos aceitos pelo usuario, tomados das sugestoes gravadas no anexo.
     */
    public ItemLista aplicarOcr(UUID embarqueId, UUID arquivoId, List<String> campos) {
        UUID org = currentOrg();
        if (campos == null || campos.isEmpty()) {
            throw LogisticsException.unprocessable("VALIDATION_ERROR", "campos",
                    "Informe ao menos um campo para aplicar.");
        }
        tx.executeWithoutResult(s -> aplicar(org, embarqueId, arquivoId, campos));
        return embarqueService.obter(embarqueId);
    }

    private void aplicar(UUID org, UUID embarqueId, UUID arquivoId, List<String> campos) {
        EmbarqueDados atual = exigirEmbarque(org, embarqueId);
        Arquivo a = exigirArquivo(org, embarqueId, arquivoId);
        JsonNode root = parse(a.ocrJson());
        JsonNode pendentes = root == null ? null : root.path("sugestoes");
        if (pendentes == null || !pendentes.isArray() || pendentes.isEmpty()) {
            throw LogisticsException.unprocessable("OCR_NO_SUGGESTIONS", "campos",
                    "N\u00e3o h\u00e1 sugest\u00f5es pendentes do OCR neste arquivo.");
        }
        Map<String, JsonNode> porCampo = new LinkedHashMap<>();
        pendentes.forEach(n -> porCampo.put(n.path("campo").asText(), n));
        Map<String, Object> novos = new LinkedHashMap<>();
        for (String campo : campos) {
            JsonNode n = porCampo.get(campo);
            if (n == null) {
                throw LogisticsException.unprocessable("VALIDATION_ERROR", "campos",
                        "Sem sugest\u00e3o pendente para o campo: " + campo);
            }
            novos.put(campo, valorParaGravar(org, campo, n.path("valorId").asText(null)));
        }
        EmbarqueDados dados = comAlteracoes(atual, novos);
        EmbarqueDados salvo;
        try {
            salvo = escrita.atualizar(org, currentUser(), dados);
        } catch (ConcurrentModificationConflictException ex) {
            throw new LogisticsException("CONCURRENT_MODIFICATION", EmbarqueApplicationService.MSG_VERSAO, 409,
                    List.of(new FieldIssue("version", EmbarqueApplicationService.MSG_VERSAO)));
        }
        // Remove das pendentes e registra como aplicadas.
        ObjectNode obj = (ObjectNode) root;
        ArrayNode restantes = mapper.createArrayNode();
        pendentes.forEach(n -> {
            if (!campos.contains(n.path("campo").asText())) {
                restantes.add(n);
            }
        });
        obj.set("sugestoes", restantes);
        ArrayNode aplicadas = obj.path("aplicadas").isArray() ? (ArrayNode) obj.get("aplicadas")
                : mapper.createArrayNode();
        campos.forEach(aplicadas::add);
        obj.set("aplicadas", aplicadas);
        arquivos.atualizarOcr(org, arquivoId, obj.toString());

        Map<String, Object> alterados = new LinkedHashMap<>(EmbarqueApplicationService.diff(atual, salvo));
        alterados.put("arquivoId", arquivoId.toString());
        historico.registrar(Tipo.EMBARQUE, embarqueId, "OCR_APLICADO", alterados);
    }

    private Object valorParaGravar(UUID org, String campo, String valor) {
        if (valor == null || valor.isBlank()) {
            throw LogisticsException.unprocessable("VALIDATION_ERROR", "campos", "Sugest\u00e3o inv\u00e1lida: " + campo);
        }
        Cadastro cad = cadastroDe(campo);
        if (cad != null) {
            UUID refId;
            try {
                refId = UUID.fromString(valor);
            } catch (IllegalArgumentException e) {
                throw LogisticsException.unprocessable("VALIDATION_ERROR", "campos", "Sugest\u00e3o inv\u00e1lida: " + campo);
            }
            if (!escrita.existe(org, cad, refId)) {
                throw LogisticsException.unprocessable("VALIDATION_ERROR", campo, "Registro n\u00e3o encontrado");
            }
            return refId;
        }
        return switch (campo) {
            case "quantity" -> {
                BigDecimal q = new BigDecimal(valor);
                if (q.signum() <= 0) {
                    throw LogisticsException.unprocessable("VALIDATION_ERROR", "quantity",
                            "Quantidade deve ser maior que zero");
                }
                yield q;
            }
            case "incoterm" -> valor;
            case "currency" -> valor;
            default -> throw LogisticsException.unprocessable("VALIDATION_ERROR", "campos",
                    "Campo n\u00e3o aplic\u00e1vel: " + campo);
        };
    }

    private static Cadastro cadastroDe(String campo) {
        return switch (campo) {
            case "exporterId", "importerId" -> Cadastro.CLIENTE;
            case "commodityId" -> Cadastro.PRODUTO;
            case "vesselId" -> Cadastro.NAVIO;
            case "portOriginId", "portDestinationId" -> Cadastro.PORTO;
            default -> null;
        };
    }

    static EmbarqueDados comAlteracoes(EmbarqueDados a, Map<String, Object> n) {
        return new EmbarqueDados(a.id(), a.shipmentNumber(), a.contractId(),
                (UUID) n.getOrDefault("exporterId", a.exporterId()),
                (UUID) n.getOrDefault("importerId", a.importerId()),
                (UUID) n.getOrDefault("commodityId", a.commodityId()),
                (BigDecimal) n.getOrDefault("quantity", a.quantity()), a.unit(),
                (String) n.getOrDefault("incoterm", a.incoterm()), a.transportMode(),
                (UUID) n.getOrDefault("vesselId", a.vesselId()), a.shippingCompanyId(), a.bookingNumber(),
                a.billOfLadingId(), a.freightType(), (UUID) n.getOrDefault("portOriginId", a.portOriginId()),
                (UUID) n.getOrDefault("portDestinationId", a.portDestinationId()), a.transshipmentPortId(),
                a.routeDescription(), a.etd(), a.eta(), a.ata(), a.trackingUrl(), a.status(), a.freightCost(),
                a.insuranceCost(), a.portCharges(), (String) n.getOrDefault("currency", a.currency()),
                a.containers(), a.version());
    }

    // ------------------------------------------------------------------ sugestoes

    /** Monta as sugestoes por tipo de documento; nomes sem correspondencia unica viram discrepancia. */
    List<Sugestao> sugerir(UUID org, String kind, Map<String, Object> ex, EmbarqueDados d, double confianca,
            List<String> discrepancias) {
        List<Sugestao> out = new ArrayList<>();
        switch (kind) {
            case BL -> {
                referencia(org, out, discrepancias, "vesselId", Cadastro.NAVIO, "Navio", texto(ex, "vessel"),
                        d.vesselId(), confianca);
                referencia(org, out, discrepancias, "portOriginId", Cadastro.PORTO, "Porto de origem",
                        texto(ex, "portLoading"), d.portOriginId(), confianca);
                referencia(org, out, discrepancias, "portDestinationId", Cadastro.PORTO, "Porto de destino",
                        texto(ex, "portDischarge"), d.portDestinationId(), confianca);
                referencia(org, out, discrepancias, "exporterId", Cadastro.CLIENTE, "Exportador",
                        texto(ex, "shipper"), d.exporterId(), confianca);
                referencia(org, out, discrepancias, "importerId", Cadastro.CLIENTE, "Importador",
                        texto(ex, "consignee"), d.importerId(), confianca);
            }
            case INVOICE -> {
                String incoterm = texto(ex, "incoterm");
                if (incoterm != null && incoterm.length() <= 10
                        && !incoterm.toUpperCase(Locale.ROOT).equals(d.incoterm())) {
                    out.add(new Sugestao("incoterm", d.incoterm(), incoterm.toUpperCase(Locale.ROOT), confianca,
                            incoterm.toUpperCase(Locale.ROOT)));
                }
                String moeda = texto(ex, "currency");
                if (moeda != null && moeda.length() == 3 && !moeda.toUpperCase(Locale.ROOT).equals(d.currency())) {
                    out.add(new Sugestao("currency", d.currency(), moeda.toUpperCase(Locale.ROOT), confianca,
                            moeda.toUpperCase(Locale.ROOT)));
                }
            }
            case PACKING -> {
                BigDecimal kg = decimal(ex.get("totalNetWeightKg"));
                BigDecimal q = kg == null ? null : paraUnidade(kg, d.unit());
                if (q != null && q.signum() > 0 && (d.quantity() == null || q.compareTo(d.quantity()) != 0)) {
                    out.add(new Sugestao("quantity", d.quantity() == null ? null : d.quantity().toPlainString(),
                            q.toPlainString(), confianca, q.toPlainString()));
                }
            }
            case CERTIFICADO -> {
                referencia(org, out, discrepancias, "exporterId", Cadastro.CLIENTE, "Exportador",
                        texto(ex, "exporterName"), d.exporterId(), confianca);
                referencia(org, out, discrepancias, "importerId", Cadastro.CLIENTE, "Importador",
                        texto(ex, "importerName"), d.importerId(), confianca);
                referencia(org, out, discrepancias, "commodityId", Cadastro.PRODUTO, "Produto",
                        texto(ex, "productName"), d.commodityId(), confianca);
            }
            default -> {
            }
        }
        return out;
    }

    private void referencia(UUID org, List<Sugestao> out, List<String> discrepancias, String campo, Cadastro cad,
            String rotulo, String lido, UUID atualId, double confianca) {
        if (lido == null) {
            return;
        }
        List<UUID> ids = arquivos.idsPorNome(org, cad, lido);
        if (ids.size() != 1) {
            discrepancias.add(rotulo + " \"" + lido + "\" "
                    + (ids.isEmpty() ? "sem correspond\u00eancia no cadastro" : "com mais de uma correspond\u00eancia no cadastro")
                    + "; o campo n\u00e3o foi preenchido.");
            return;
        }
        UUID id = ids.get(0);
        if (id.equals(atualId)) {
            return;
        }
        String atual = atualId == null ? null : arquivos.nomeDe(org, cad, atualId).orElse(null);
        String sugerido = arquivos.nomeDe(org, cad, id).orElse(lido);
        out.add(new Sugestao(campo, atual, sugerido, confianca, id.toString()));
    }

    /** Peso liquido em kg para a unidade do embarque (KG, MT ou TON; toneladas = kg / 1000). */
    static BigDecimal paraUnidade(BigDecimal kg, String unit) {
        if ("KG".equals(unit)) {
            return kg.stripTrailingZeros();
        }
        return kg.divide(BigDecimal.valueOf(1000), 3, RoundingMode.HALF_UP).stripTrailingZeros();
    }

    private static String texto(Map<String, Object> ex, String chave) {
        Object v = ex.get(chave);
        if (v == null) {
            return null;
        }
        String s = v.toString().trim();
        return s.isEmpty() ? null : s;
    }

    private static BigDecimal decimal(Object v) {
        if (v == null) {
            return null;
        }
        try {
            return new BigDecimal(v.toString());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    // ------------------------------------------------------------------ validacao e utilitarios

    static String normalizarKind(String docKind) {
        String k = docKind == null ? "" : docKind.trim().toUpperCase(Locale.ROOT);
        if ("INVOICE".equals(k)) {
            k = INVOICE;
        }
        if (!OCR_KINDS.contains(k) && !OUTRO.equals(k)) {
            throw LogisticsException.unprocessable("VALIDATION_ERROR", "docKind",
                    "Tipo de documento inv\u00e1lido: " + docKind);
        }
        return k;
    }

    private static LogisticsException arquivoInvalido(String causa) {
        return LogisticsException.unprocessable("VALIDATION_ERROR", "file", causa);
    }

    /** Detecta o MIME pelo conteudo (magic bytes): PDF, PNG ou JPEG. */
    static String detectMime(byte[] b) {
        if (b.length >= 5 && b[0] == '%' && b[1] == 'P' && b[2] == 'D' && b[3] == 'F' && b[4] == '-') {
            return "application/pdf";
        }
        if (b.length >= 8 && (b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G') {
            return "image/png";
        }
        if (b.length >= 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF) {
            return "image/jpeg";
        }
        return null;
    }

    static String safeName(String name) {
        String n = name == null ? "" : name.replace('\\', '/');
        n = n.substring(n.lastIndexOf('/') + 1).replaceAll("[^A-Za-z0-9._-]", "_");
        if (n.isBlank()) {
            n = "documento";
        }
        return n.length() > 100 ? n.substring(n.length() - 100) : n;
    }

    private static ArquivoView view(Arquivo a) {
        return new ArquivoView(a.id(), a.embarqueId(), a.docKind(), a.fileName(), a.mime(), a.sizeBytes(),
                a.uploadedBy(), a.uploadedAt(), a.ocrJson() != null);
    }

    private EmbarqueDados exigirEmbarque(UUID org, UUID id) {
        return escrita.buscar(org, id)
                .orElseThrow(() -> LogisticsException.notFound("NOT_FOUND", "Embarque n\u00e3o encontrado: " + id));
    }

    private Arquivo exigirArquivo(UUID org, UUID embarqueId, UUID arquivoId) {
        exigirEmbarque(org, embarqueId);
        return arquivos.buscar(org, embarqueId, arquivoId).orElseThrow(
                () -> LogisticsException.notFound("NOT_FOUND", "Arquivo n\u00e3o encontrado: " + arquivoId));
    }

    private String toJson(OcrView v, OcrExtractionView r) {
        ObjectNode n = mapper.createObjectNode();
        n.put("score", v.score());
        n.put("needsReview", v.needsReview());
        n.put("provider", r.provider());
        n.put("model", r.model());
        n.set("discrepancias", mapper.valueToTree(v.discrepancias()));
        n.set("sugestoes", mapper.valueToTree(v.sugestoes()));
        n.set("aplicadas", mapper.createArrayNode());
        return n.toString();
    }

    private JsonNode parse(String json) {
        try {
            return json == null ? null : mapper.readTree(json);
        } catch (Exception e) {
            return null;
        }
    }

    private static UUID currentOrg() {
        return OrganizationContextHolder.current().organizationId().value();
    }

    private static UUID currentUser() {
        return OrganizationContextHolder.current().userId();
    }
}
