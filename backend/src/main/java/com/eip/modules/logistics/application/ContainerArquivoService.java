package com.eip.modules.logistics.application;

import java.time.LocalDate;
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
import com.eip.modules.logistics.application.ContainerApplicationService.Detalhe;
import com.eip.modules.logistics.application.EmbarqueArquivoService.DownloadView;
import com.eip.modules.logistics.application.EmbarqueArquivoService.OcrView;
import com.eip.modules.logistics.application.EmbarqueArquivoService.Sugestao;
import com.eip.modules.logistics.domain.model.HistoricoAlteracao.Tipo;
import com.eip.modules.logistics.domain.model.LogisticsException;
import com.eip.modules.logistics.domain.port.out.ContainerArquivoPort;
import com.eip.modules.logistics.domain.port.out.ContainerArquivoPort.Arquivo;
import com.eip.modules.logistics.domain.port.out.ContainerGestaoPort;
import com.eip.modules.logistics.domain.port.out.ContainerGestaoPort.ContainerGravacao;
import com.eip.modules.logistics.domain.port.out.ContainerGestaoPort.ContainerLinha;
import com.eip.modules.logistics.domain.port.out.EmbarqueArquivoPort;
import com.eip.modules.logistics.domain.port.out.EmbarqueEscritaPort;
import com.eip.modules.logistics.domain.port.out.EmbarqueEscritaPort.Cadastro;
import com.eip.platform.tenant.OrganizationContextHolder;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import lombok.RequiredArgsConstructor;

/**
 * Anexos do container e OCR (requisitos 22.1 a 22.3 e 22.8 a 22.11). O binario vai para o Servico_Armazenamento
 * (PDF, PNG ou JPEG de ate 15 MB; 422 no campo {@code file} com a causa); o download usa URL assinada. O OCR usa
 * {@link OcrExtractionUseCase} (medido na franquia de IA) e as sugestoes ficam gravadas no anexo: so alteram o
 * container quando o usuario as aplica explicitamente. Nomes lidos sem correspondencia unica no cadastro viram
 * discrepancia e nao sao gravados. Chamadas externas (storage, OCR) ficam fora das transacoes de banco.
 */
@Service
@RequiredArgsConstructor
public class ContainerArquivoService {

    static final long MAX_BYTES = 15L * 1024 * 1024;
    static final String OUTRO = "OUTRO";
    static final String BL = "BILL_OF_LADING";
    static final String PACKING = "PACKING_LIST";
    static final String INVOICE = "COMMERCIAL_INVOICE";
    static final Set<String> KINDS = Set.of(BL, PACKING, INVOICE, OUTRO);
    /** Tipos com extracao por OCR e sugestoes para o container. */
    static final Set<String> OCR_KINDS = Set.of(BL);

    private final ContainerArquivoPort arquivos;
    private final ContainerGestaoPort containers;
    private final ContainerApplicationService detalhes;
    private final EmbarqueArquivoPort cadastros;
    private final EmbarqueEscritaPort escrita;
    private final HistoricoAlteracoesService historico;
    private final StoragePort storage;
    private final OcrExtractionUseCase ocr;
    private final ObjectMapper mapper;
    private final TransactionOperations tx;

    /** Metadados do anexo. */
    public record ArquivoView(UUID id, UUID containerId, String docKind, String fileName, String mime,
            long sizeBytes, UUID uploadedBy, OffsetDateTime uploadedAt, boolean ocrExecutado) {
    }

    // ------------------------------------------------------------------ upload / lista / download

    public ArquivoView anexar(UUID containerId, String docKind, String fileName, byte[] bytes) {
        UUID org = currentOrg();
        String kind = normalizarKind(docKind);
        String mime = validarArquivo(bytes);
        tx.executeWithoutResult(s -> exigirContainer(org, containerId));
        UUID arquivoId = UUID.randomUUID();
        String nome = EmbarqueArquivoService.safeName(fileName);
        String key = storage.buildKey(org, arquivoId, nome);
        String uri = storage.upload(key, bytes, mime);
        Arquivo novo = new Arquivo(arquivoId, containerId, org, kind, nome, mime, bytes.length, key, uri, null,
                currentUser(), OffsetDateTime.now());
        tx.executeWithoutResult(s -> {
            arquivos.inserir(novo);
            Map<String, Object> campos = new LinkedHashMap<>();
            campos.put("arquivoId", arquivoId.toString());
            campos.put("docKind", kind);
            campos.put("fileName", nome);
            campos.put("sizeBytes", (long) bytes.length);
            historico.registrar(Tipo.CONTAINER, containerId, "ANEXO_ADICIONADO", campos);
        });
        return view(novo);
    }

    public List<ArquivoView> listar(UUID containerId) {
        UUID org = currentOrg();
        return tx.execute(s -> {
            exigirContainer(org, containerId);
            return arquivos.listar(org, containerId).stream().map(ContainerArquivoService::view).toList();
        });
    }

    public DownloadView download(UUID containerId, UUID arquivoId) {
        UUID org = currentOrg();
        Arquivo a = tx.execute(s -> exigirArquivo(org, containerId, arquivoId));
        StoragePort.SignedUrl url = storage.signedDownload(a.storageKey());
        return new DownloadView(url.url(), url.expiresAt());
    }

    // ------------------------------------------------------------------ OCR

    public OcrView extrair(UUID containerId, UUID arquivoId) {
        UUID org = currentOrg();
        record Ctx(ContainerLinha container, Arquivo arquivo) {
        }
        Ctx ctx = tx.execute(s -> new Ctx(exigirContainer(org, containerId),
                exigirArquivo(org, containerId, arquivoId)));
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
        return tx.execute(s -> {
            List<Sugestao> sugestoes = sugerir(org, ex, ctx.container(), r.completenessScore() / 100.0, discrepancias);
            OcrView v = new OcrView(arquivoId, a.docKind(), true, r.completenessScore(), r.needsReview(),
                    List.copyOf(discrepancias), List.copyOf(sugestoes));
            arquivos.atualizarOcr(org, arquivoId, toJson(v, r));
            return v;
        });
    }

    /** Aplica ao container somente os campos aceitos pelo usuario, tomados das sugestoes gravadas no anexo. */
    public Detalhe aplicarOcr(UUID containerId, UUID arquivoId, List<String> campos) {
        UUID org = currentOrg();
        if (campos == null || campos.isEmpty()) {
            throw LogisticsException.unprocessable("VALIDATION_ERROR", "campos",
                    "Informe ao menos um campo para aplicar.");
        }
        tx.executeWithoutResult(s -> aplicar(org, containerId, arquivoId, campos));
        return detalhes.detalhe(containerId);
    }

    private void aplicar(UUID org, UUID containerId, UUID arquivoId, List<String> campos) {
        ContainerLinha atual = exigirContainer(org, containerId);
        Arquivo a = exigirArquivo(org, containerId, arquivoId);
        JsonNode root = parse(a.ocrJson());
        JsonNode pendentes = root == null ? null : root.path("sugestoes");
        if (pendentes == null || !pendentes.isArray() || pendentes.isEmpty()) {
            throw LogisticsException.unprocessable("OCR_NO_SUGGESTIONS", "campos",
                    "N\u00e3o h\u00e1 sugest\u00f5es pendentes do OCR neste arquivo.");
        }
        Map<String, JsonNode> porCampo = new LinkedHashMap<>();
        pendentes.forEach(n -> porCampo.put(n.path("campo").asText(), n));
        Map<String, UUID> novos = new LinkedHashMap<>();
        for (String campo : campos) {
            JsonNode n = porCampo.get(campo);
            if (n == null) {
                throw LogisticsException.unprocessable("VALIDATION_ERROR", "campos",
                        "Sem sugest\u00e3o pendente para o campo: " + campo);
            }
            novos.put(campo, valorParaGravar(org, campo, n.path("valorId").asText(null)));
        }
        ContainerGravacao antes = ContainerApplicationService.gravacaoDe(atual, atual.status(),
                new LocalDate[] {atual.gateIn(), atual.embarque(), atual.descarga(), atual.gateOut(),
                    atual.devolucao()});
        ContainerGravacao depois = comAlteracoes(antes, novos);
        if (!containers.atualizar(org, depois, atual.version())) {
            throw new LogisticsException("CONCURRENT_MODIFICATION", ContainerApplicationService.MSG_VERSAO, 409,
                    List.of(new LogisticsException.FieldIssue("version", ContainerApplicationService.MSG_VERSAO)));
        }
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

        Map<String, Object> alterados = new LinkedHashMap<>(ContainerApplicationService.diff(
                ContainerApplicationService.camposDe(antes), ContainerApplicationService.camposDe(depois)));
        alterados.put("arquivoId", arquivoId.toString());
        historico.registrar(Tipo.CONTAINER, containerId, "OCR_APLICADO", alterados);
    }

    static ContainerGravacao comAlteracoes(ContainerGravacao g, Map<String, UUID> n) {
        return new ContainerGravacao(g.id(), g.numero(), g.tamanho(), g.tipoEquipamento(), g.tipoLegado(),
                g.status(), g.embarqueId(), n.getOrDefault("vesselId", g.navioId()), g.bookingNumber(),
                g.billOfLadingId(), g.commodityId(), n.getOrDefault("shipperId", g.shipperId()),
                n.getOrDefault("consigneeId", g.consigneeId()), n.getOrDefault("originPortId", g.portoOrigemId()),
                n.getOrDefault("destinationPortId", g.portoDestinoId()), g.grossWeight(), g.sealNumber(),
                g.freeDays(), g.taxaDemurrage(), g.freeDaysDetention(), g.taxaDetention(), g.gateIn(), g.embarque(),
                g.descarga(), g.gateOut(), g.devolucao());
    }

    private UUID valorParaGravar(UUID org, String campo, String valor) {
        Cadastro cad = cadastroDe(campo);
        if (cad == null || valor == null || valor.isBlank()) {
            throw LogisticsException.unprocessable("VALIDATION_ERROR", "campos", "Sugest\u00e3o inv\u00e1lida: " + campo);
        }
        UUID id;
        try {
            id = UUID.fromString(valor);
        } catch (IllegalArgumentException e) {
            throw LogisticsException.unprocessable("VALIDATION_ERROR", "campos", "Sugest\u00e3o inv\u00e1lida: " + campo);
        }
        if (!escrita.existe(org, cad, id)) {
            throw LogisticsException.unprocessable("VALIDATION_ERROR", campo, "Registro n\u00e3o encontrado");
        }
        return id;
    }

    private static Cadastro cadastroDe(String campo) {
        return switch (campo) {
            case "shipperId", "consigneeId" -> Cadastro.CLIENTE;
            case "vesselId" -> Cadastro.NAVIO;
            case "originPortId", "destinationPortId" -> Cadastro.PORTO;
            default -> null;
        };
    }

    // ------------------------------------------------------------------ sugestoes

    /** Sugestoes do BL para navio, portos, shipper e consignee; nomes sem correspondencia unica viram discrepancia. */
    List<Sugestao> sugerir(UUID org, Map<String, Object> ex, ContainerLinha c, double confianca,
            List<String> discrepancias) {
        List<Sugestao> out = new ArrayList<>();
        referencia(org, out, discrepancias, "vesselId", Cadastro.NAVIO, "Navio", texto(ex, "vessel"), c.navioId(),
                confianca);
        referencia(org, out, discrepancias, "originPortId", Cadastro.PORTO, "Porto de origem",
                texto(ex, "portLoading"), c.portoOrigemId(), confianca);
        referencia(org, out, discrepancias, "destinationPortId", Cadastro.PORTO, "Porto de destino",
                texto(ex, "portDischarge"), c.portoDestinoId(), confianca);
        referencia(org, out, discrepancias, "shipperId", Cadastro.CLIENTE, "Shipper", texto(ex, "shipper"),
                c.shipperId(), confianca);
        referencia(org, out, discrepancias, "consigneeId", Cadastro.CLIENTE, "Consignee", texto(ex, "consignee"),
                c.consigneeId(), confianca);
        return out;
    }

    private void referencia(UUID org, List<Sugestao> out, List<String> discrepancias, String campo, Cadastro cad,
            String rotulo, String lido, UUID atualId, double confianca) {
        if (lido == null) {
            return;
        }
        List<UUID> ids = cadastros.idsPorNome(org, cad, lido);
        if (ids.size() != 1) {
            discrepancias.add(rotulo + " \"" + lido + "\" "
                    + (ids.isEmpty() ? "sem correspond\u00eancia no cadastro"
                            : "com mais de uma correspond\u00eancia no cadastro")
                    + "; o campo n\u00e3o foi preenchido.");
            return;
        }
        UUID id = ids.get(0);
        if (id.equals(atualId)) {
            return;
        }
        String atual = atualId == null ? null : cadastros.nomeDe(org, cad, atualId).orElse(null);
        String sugerido = cadastros.nomeDe(org, cad, id).orElse(lido);
        out.add(new Sugestao(campo, atual, sugerido, confianca, id.toString()));
    }

    private static String texto(Map<String, Object> ex, String chave) {
        Object v = ex.get(chave);
        if (v == null) {
            return null;
        }
        String s = v.toString().trim();
        return s.isEmpty() ? null : s;
    }

    // ------------------------------------------------------------------ validacao e utilitarios

    /**
     * Valida tamanho e formato (magic bytes) e devolve o MIME: PDF, PNG ou JPEG de ate 15 MB. 422 no campo
     * {@code file} com a causa.
     */
    static String validarArquivo(byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            throw arquivoInvalido("Arquivo ausente ou vazio.");
        }
        if (bytes.length > MAX_BYTES) {
            throw arquivoInvalido("O arquivo excede o limite de 15 MB.");
        }
        String mime = EmbarqueArquivoService.detectMime(bytes);
        if (mime == null) {
            throw arquivoInvalido("Formato n\u00e3o suportado. Envie PDF, PNG ou JPEG.");
        }
        return mime;
    }

    static String normalizarKind(String docKind) {
        String k = docKind == null || docKind.isBlank() ? OUTRO : docKind.trim().toUpperCase(Locale.ROOT);
        if ("INVOICE".equals(k)) {
            k = INVOICE;
        }
        if (!KINDS.contains(k)) {
            throw LogisticsException.unprocessable("VALIDATION_ERROR", "docKind",
                    "Tipo de documento inv\u00e1lido: " + docKind);
        }
        return k;
    }

    private static LogisticsException arquivoInvalido(String causa) {
        return LogisticsException.unprocessable("VALIDATION_ERROR", "file", causa);
    }

    private static ArquivoView view(Arquivo a) {
        return new ArquivoView(a.id(), a.containerId(), a.docKind(), a.fileName(), a.mime(), a.sizeBytes(),
                a.uploadedBy(), a.uploadedAt(), a.ocrJson() != null);
    }

    private ContainerLinha exigirContainer(UUID org, UUID id) {
        return containers.buscar(org, id)
                .orElseThrow(() -> LogisticsException.notFound("NOT_FOUND", "Container n\u00e3o encontrado: " + id));
    }

    private Arquivo exigirArquivo(UUID org, UUID containerId, UUID arquivoId) {
        exigirContainer(org, containerId);
        return arquivos.buscar(org, containerId, arquivoId).orElseThrow(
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
