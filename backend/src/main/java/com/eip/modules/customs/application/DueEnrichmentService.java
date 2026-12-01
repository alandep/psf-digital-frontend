package com.eip.modules.customs.application;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

import org.springframework.stereotype.Service;

import com.eip.modules.ai.domain.port.in.AnalyzeUseCase;
import com.eip.modules.ai.domain.port.in.AnalyzeUseCase.AnalysisView;
import com.eip.modules.ai.domain.port.in.AnalyzeUseCase.AnalyzeCommand;
import com.eip.modules.ai.domain.port.in.OcrExtractionUseCase;
import com.eip.modules.ai.domain.port.in.OcrExtractionUseCase.OcrCommand;
import com.eip.modules.ai.domain.port.in.OcrExtractionUseCase.OcrExtractionView;
import com.eip.modules.customs.application.DueViews.AiSuggestionView;
import com.eip.modules.customs.application.DueViews.DocumentUploadView;
import com.eip.modules.customs.application.DueViews.DownloadView;
import com.eip.modules.customs.application.DueViews.DueAttributeView;
import com.eip.modules.customs.application.DueViews.DueView;
import com.eip.modules.customs.application.DueViews.InsightPayload;
import com.eip.modules.customs.application.DueViews.InsightView;
import com.eip.modules.customs.application.DueViews.OcrSuggestionView;
import com.eip.modules.customs.application.DueViews.OcrView;
import com.eip.modules.customs.domain.model.DueException;
import com.eip.modules.customs.domain.model.DueModel.Attribute;
import com.eip.modules.customs.domain.model.DueModel.DocumentRecord;
import com.eip.modules.customs.domain.model.DueModel.Due;
import com.eip.modules.customs.domain.model.DueModel.Event;
import com.eip.modules.customs.domain.model.DueModel.Header;
import com.eip.modules.customs.domain.model.DueModel.Insight;
import com.eip.modules.customs.domain.model.DueModel.Item;
import com.eip.modules.customs.domain.model.DueStatus;
import com.eip.modules.customs.domain.port.out.DuePort;
import com.eip.modules.document.api.StoragePort;
import com.eip.modules.integration.api.DueLookupApi;
import com.eip.modules.integration.api.DueLookupApi.LookupException;
import com.eip.modules.integration.api.DueLookupApi.LookupResult;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import lombok.RequiredArgsConstructor;

/**
 * DU-E etapa B: upload com OCR, aplicacao de sugestoes, download, insights e atributos por IA, sincronizacao
 * Siscomex (somente leitura). Chamadas externas (storage, OCR, IA, Portal Unico) ficam fora das transacoes de banco.
 */
@Service
@RequiredArgsConstructor
public class DueEnrichmentService {

    static final long MAX_BYTES = 15L * 1024 * 1024;
    static final Set<String> DOC_TYPES = Set.of("COMMERCIAL_INVOICE", "PACKING_LIST", "CERTIFICADO_ORIGEM",
            "CERTIFICADO_FITOSSANITARIO", "BL_AWB", "CONTRATO", "OUTRO");
    static final Set<String> OCR_TYPES = Set.of("COMMERCIAL_INVOICE", "PACKING_LIST");

    private final DuePort port;
    private final DueService due;
    private final StoragePort storage;
    private final OcrExtractionUseCase ocr;
    private final AnalyzeUseCase ai;
    private final DueLookupApi lookup;

    // ------------------------------------------------------------ documentos + OCR

    public DocumentUploadView upload(UUID org, UUID userId, String ip, UUID id, String docType, String fileName,
            byte[] bytes) {
        String type = docType == null ? "" : docType.trim().toUpperCase(Locale.ROOT);
        if (!DOC_TYPES.contains(type)) {
            throw DueException.invalid("Tipo de documento inválido: " + docType + ".");
        }
        if (bytes == null || bytes.length == 0) {
            throw DueException.invalid("Arquivo ausente ou vazio.");
        }
        if (bytes.length > MAX_BYTES) {
            throw DueException.invalid("O arquivo excede o limite de 15 MB.");
        }
        String mime = detectMime(bytes);
        if (mime == null) {
            throw DueException.invalid("Formato não suportado. Envie PDF, PNG ou JPEG.");
        }
        DueService.Snapshot snap = port.inTenant(org, () -> {
            due.requireEditable(org, id);
            return due.snapshot(org, id);
        });
        UUID docId = UUID.randomUUID();
        String safeName = safeName(fileName);
        String key = storage.buildKey(org, docId, safeName);
        String uri = storage.upload(key, bytes, mime);

        OcrView view = null;
        String status = "VALID";
        String docNumber = null;
        Integer score = null;
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("storageKey", key);
        summary.put("storageUri", uri);
        summary.put("fileName", safeName);
        summary.put("mediaType", mime);
        summary.put("sizeBytes", bytes.length);
        if (OCR_TYPES.contains(type)) {
            try {
                OcrExtractionView r = ocr.extract(new OcrCommand(uri, mime, type));
                @SuppressWarnings("unchecked")
                Map<String, Object> ex = r.extraction() == null ? Map.of()
                        : DueAiSupport.MAPPER.convertValue(r.extraction(), Map.class);
                List<OcrSuggestionView> sug = DueOcrSupport.suggest(snap.due(), snap.items(), type, ex,
                        r.completenessScore()).stream()
                        .map(s -> new OcrSuggestionView(s.campo(), s.valorAtual(), s.valorSugerido(), s.confianca()))
                        .toList();
                view = new OcrView(r.completenessScore(), r.needsReview(),
                        r.discrepancies() == null ? List.of() : r.discrepancies(), sug);
                score = r.completenessScore();
                docNumber = DueOcrSupport.str(ex.get("PACKING_LIST".equals(type) ? "reference" : "invoiceNumber"));
                summary.put("provider", r.provider());
                summary.put("model", r.model());
            } catch (RuntimeException e) {
                status = "PENDING";
                score = 0;
                view = new OcrView(0, true, List.of("Falha ao extrair o documento por OCR: " + message(e)
                        + " O arquivo foi salvo; tente novamente mais tarde."), List.of());
            }
            summary.put("ocr", view);
        }
        final OcrView ocrView = view;
        final String st = status;
        final String number = docNumber;
        final Integer sc = score;
        final String summaryJson = json(summary);
        return port.inTenant(org, () -> {
            port.addDocument(org, id, docId, docId, type, number, null, st, sc, summaryJson);
            port.touch(org, id);
            String detail = "Documento " + type + " anexado (" + safeName + ")";
            audit(org, id, userId, ip, "Documento anexado", detail, "EIP");
            if (ocrView != null) {
                audit(org, id, userId, ip, "OCR do documento", "Score " + ocrView.score() + ", "
                        + ocrView.sugestoes().size() + " sugestão(ões), revisão necessária: "
                        + ocrView.needsReview() + ".", "OCR");
            }
            due.refresh(org, id);
            DocumentRecord rec = port.documentRecords(org, id).stream()
                    .filter(d -> d.document().id().equals(docId)).findFirst().orElseThrow();
            return new DocumentUploadView(DueService.documentView(id, rec.document()), ocrView);
        });
    }

    public DueView applySuggestions(UUID org, UUID userId, String ip, UUID id, List<String> campos) {
        if (campos == null || campos.isEmpty()) {
            throw DueException.invalid("Informe ao menos um campo em \"campos\".");
        }
        return port.inTenant(org, () -> {
            Due d = due.requireEditable(org, id);
            List<DocumentRecord> recs = new ArrayList<>(port.documentRecords(org, id));
            java.util.Collections.reverse(recs);
            for (DocumentRecord rec : recs) {
                JsonNode root = parse(rec.summaryJson());
                JsonNode sugs = root == null ? null : root.path("ocr").path("sugestoes");
                if (sugs == null || !sugs.isArray() || sugs.isEmpty()) {
                    continue;
                }
                Header header = DueService.headerOf(d);
                List<String> applied = new ArrayList<>();
                List<JsonNode> keep = new ArrayList<>();
                List<Item> newItems = null;
                for (JsonNode s : sugs) {
                    String campo = s.path("campo").asText();
                    if (!campos.contains(campo)) {
                        keep.add(s);
                        continue;
                    }
                    if (DueOcrSupport.ITEMS.equals(campo)) {
                        newItems = DueOcrSupport.toItems(DueAiSupport.MAPPER.convertValue(s.get("valorSugerido"),
                                Object.class));
                    } else {
                        header = DueOcrSupport.applyScalar(header, campo, s.path("valorSugerido").asText());
                    }
                    applied.add(campo);
                }
                if (applied.isEmpty()) {
                    continue;
                }
                if (!header.equals(DueService.headerOf(d))
                        && !port.update(d, header, d.version())) {
                    throw DueException.conflict(
                            "A DU-E foi alterada por outro usuário. Recarregue e tente novamente.");
                }
                if (newItems != null) {
                    port.replaceItems(org, id, newItems);
                }
                port.touch(org, id);
                ObjectNode ocrNode = (ObjectNode) root.get("ocr");
                ArrayNode remaining = DueAiSupport.MAPPER.createArrayNode();
                keep.forEach(remaining::add);
                ocrNode.set("sugestoes", remaining);
                ArrayNode done = ocrNode.has("aplicadas") && ocrNode.get("aplicadas").isArray()
                        ? (ArrayNode) ocrNode.get("aplicadas") : DueAiSupport.MAPPER.createArrayNode();
                applied.forEach(done::add);
                ocrNode.set("aplicadas", done);
                port.updateDocumentSummary(org, rec.document().id(), root.toString());
                audit(org, id, userId, ip, "Sugestões do OCR aplicadas",
                        "Origem OCR (" + rec.document().docType() + "): " + String.join(", ", applied) + ".", "OCR");
                return due.refresh(org, id);
            }
            throw DueException.unprocessable("DUE_NO_SUGGESTIONS",
                    "Não há sugestões pendentes do OCR para os campos informados.");
        });
    }

    public DownloadView download(UUID org, UUID id, UUID docId) {
        String key = port.inTenant(org, () -> {
            due.require(org, id);
            DocumentRecord rec = port.documentRecords(org, id).stream()
                    .filter(d -> d.document().id().equals(docId)).findFirst()
                    .orElseThrow(() -> new DueException("DUE_DOCUMENT_NOT_FOUND", "Documento não encontrado.", 404));
            JsonNode root = parse(rec.summaryJson());
            String k = root == null ? "" : root.path("storageKey").asText("");
            if (k.isBlank()) {
                throw new DueException("DUE_DOCUMENT_NOT_FOUND", "O arquivo deste documento não está disponível.", 404);
            }
            return k;
        });
        StoragePort.SignedUrl url = storage.signedDownload(key);
        return new DownloadView(url.url(), url.expiresAt());
    }

    // ------------------------------------------------------------ IA

    public InsightView generateInsight(UUID org, UUID userId, String ip, UUID id) {
        record Ctx(String input, String hash, Optional<Insight> saved, int score) {
        }
        Ctx ctx = port.inTenant(org, () -> {
            DueService.Snapshot s = due.snapshot(org, id);
            String input = s.inputJson();
            return new Ctx(input, DueAiSupport.sha256(input), port.insight(org, id), s.base().score());
        });
        Optional<InsightView> reused = reuse(ctx.saved(), ctx.hash());
        if (reused.isPresent()) {
            return reused.get();
        }
        AnalysisView r = ai.analyze(new AnalyzeCommand("RISK_ANALYSIS", DueAiSupport.insightPrompt(ctx.input())));
        DueAiSupport.Parsed p = DueAiSupport.parseInsight(r.output());
        InsightPayload payload = payload(ctx.score(), p);
        String model = r.model();
        return port.inTenant(org, () -> {
            port.saveInsight(org, id, json(payload), ctx.hash(), model);
            audit(org, id, userId, ip, "Insights de IA gerados", p.suggestions().size() + " sugestão(ões), "
                    + p.bottlenecks().size() + " gargalo(s); ajuste de rejeição " + p.adjustment() + ".", "IA");
            due.refresh(org, id);
            Insight saved = port.insight(org, id).orElseThrow();
            return view(payload, saved.model(), saved.generatedAt(), false);
        });
    }

    public InsightView latestInsight(UUID org, UUID id) {
        return port.inTenant(org, () -> {
            due.require(org, id);
            Insight in = port.insight(org, id).orElseThrow(() -> new DueException("DUE_INSIGHT_NOT_FOUND",
                    "Ainda não há insights de IA para esta DU-E.", 404));
            return view(readPayload(in.payloadJson()), in.model(), in.generatedAt(), true);
        });
    }

    public List<DueAttributeView> suggestAttributes(UUID org, UUID userId, String ip, UUID id) {
        List<Item> items = port.inTenant(org, () -> {
            due.requireEditable(org, id);
            return port.items(org, id);
        });
        Set<String> ncms = new TreeSet<>();
        List<Item> withNcm = new ArrayList<>();
        for (Item i : items) {
            if (i.ncm() != null && i.ncm().matches("\\d{8}")) {
                ncms.add(i.ncm());
                withNcm.add(i);
            }
        }
        if (ncms.isEmpty()) {
            throw DueException.unprocessable("DUE_NCM_REQUIRED",
                    "Informe ao menos um item com NCM de 8 dígitos para sugerir atributos.");
        }
        AnalysisView r = ai.analyze(new AnalyzeCommand("NCM_CLASSIFICATION", DueAiSupport.attributesPrompt(withNcm)));
        List<Attribute> suggested = DueAiSupport.parseAttributes(r.output(), ncms);
        return port.inTenant(org, () -> {
            due.requireEditable(org, id);
            List<Attribute> merged = DueAiSupport.mergeAttributes(port.attributes(org, id), suggested);
            port.replaceAttributes(org, id, merged);
            port.touch(org, id);
            audit(org, id, userId, ip, "Atributos sugeridos por IA", suggested.size()
                    + " atributo(s) sugerido(s) para " + ncms.size() + " NCM(s).", "IA");
            due.refresh(org, id);
            return port.attributes(org, id).stream().map(a -> DueService.attributeView(id, a)).toList();
        });
    }

    // ------------------------------------------------------------ Siscomex

    public DueView syncSiscomex(UUID org, UUID userId, String ip, UUID id, String numeroOficial) {
        Due current = port.inTenant(org, () -> due.require(org, id));
        String numero = numeroOficial != null && !numeroOficial.isBlank() ? numeroOficial.trim()
                : current.numeroOficial();
        if (numero == null || numero.isBlank()) {
            throw DueException.unprocessable("DUE_NUMERO_OFICIAL_REQUIRED",
                    "Informe o número oficial da DU-E para sincronizar com o Portal Único.");
        }
        LookupResult res;
        try {
            res = lookup.due(org, userId, ip, numero);
        } catch (LookupException e) {
            throw new DueException(e.code(), e.getMessage(), e.httpStatus());
        }
        return port.inTenant(org, () -> {
            Due d = due.require(org, id);
            port.saveSnapshot(org, id, res.json(), numero);
            Optional<DueStatus> target = DueSiscomexSupport.status(res.json(), DueAiSupport.MAPPER);
            if (target.isPresent() && target.get() != d.status()) {
                Due fresh = due.require(org, id);
                if (!port.update(fresh.withStatus(target.get(), numero), DueService.headerOf(fresh),
                        fresh.version())) {
                    throw DueException.conflict(
                            "A DU-E foi alterada por outro usuário. Recarregue e tente novamente.");
                }
                port.addEvent(new Event(UUID.randomUUID(), id, org, "STATUS", target.get().name(),
                        "Status atualizado pelo Siscomex para " + target.get().label(),
                        "Consulta " + res.environment() + " em " + res.consultedAt() + " (DU-E " + numero + ").",
                        "SISCOMEX", userId, port.userName(userId), ip, null));
            } else {
                audit(org, id, userId, ip, "Sincronização com o Siscomex", target.isPresent()
                        ? "Situação oficial inalterada (" + target.get().label() + ")."
                        : "DU-E " + numero + " consultada; situação oficial não reconhecida, status mantido.",
                        "SISCOMEX");
            }
            return due.refresh(org, id);
        });
    }

    // ------------------------------------------------------------ puro (testavel)

    /** Reaproveita o insight salvo quando o hash da entrada e igual. */
    static Optional<InsightView> reuse(Optional<Insight> saved, String hash) {
        return saved.filter(s -> hash.equals(s.inputHash()))
                .map(s -> view(readPayload(s.payloadJson()), s.model(), s.generatedAt(), true));
    }

    static InsightPayload payload(int score, DueAiSupport.Parsed p) {
        return new InsightPayload(score, DueAiSupport.rejection(score, p.adjustment()), p.adjustment(),
                p.bottlenecks(), p.suggestions().stream().map(s -> new AiSuggestionView(s.field(), s.suggestion(),
                        s.reason(), s.source(), s.confidence(), s.impact())).toList(), p.executiveSummary());
    }

    static InsightView view(InsightPayload p, String model, OffsetDateTime at, boolean cached) {
        return new InsightView(p.complianceScore(), p.rejectionProbability(), p.bottlenecks(), p.suggestions(),
                p.executiveSummary(), model, at, cached);
    }

    static InsightPayload readPayload(String json) {
        try {
            return DueAiSupport.MAPPER.readValue(json, InsightPayload.class);
        } catch (Exception e) {
            throw new DueException("DUE_INSIGHT_CORRUPT", "O insight salvo está ilegível; gere novamente.", 500);
        }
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

    // ------------------------------------------------------------ internos

    private void audit(UUID org, UUID id, UUID userId, String ip, String action, String details,
            String integration) {
        port.addEvent(new Event(UUID.randomUUID(), id, org, "AUDIT", null, action, details, integration, userId,
                port.userName(userId), ip, null));
    }

    private static String safeName(String name) {
        String n = name == null ? "" : name.replace('\\', '/');
        n = n.substring(n.lastIndexOf('/') + 1).replaceAll("[^A-Za-z0-9._-]", "_");
        if (n.isBlank()) {
            n = "documento";
        }
        return n.length() > 100 ? n.substring(n.length() - 100) : n;
    }

    private static String message(RuntimeException e) {
        return e.getMessage() == null || e.getMessage().isBlank() ? e.getClass().getSimpleName() : e.getMessage();
    }

    private static JsonNode parse(String json) {
        try {
            return json == null ? null : DueAiSupport.MAPPER.readTree(json);
        } catch (Exception e) {
            return null;
        }
    }

    private static String json(Object o) {
        try {
            return DueAiSupport.MAPPER.writeValueAsString(o);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
