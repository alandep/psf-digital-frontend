package com.eip.modules.customs.application;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;

import com.eip.modules.ai.domain.port.in.AnalyzeUseCase;
import com.eip.modules.ai.domain.port.in.AnalyzeUseCase.AnalysisView;
import com.eip.modules.ai.domain.port.in.AnalyzeUseCase.AnalyzeCommand;
import com.eip.modules.ai.domain.port.in.OcrExtractionUseCase;
import com.eip.modules.ai.domain.port.in.OcrExtractionUseCase.OcrCommand;
import com.eip.modules.ai.domain.port.in.OcrExtractionUseCase.OcrExtractionView;
import com.eip.modules.customs.application.PackViews.DocumentView;
import com.eip.modules.customs.application.PackViews.PackingListView;
import com.eip.modules.customs.domain.model.DueException;
import com.eip.modules.customs.domain.model.PackModel.Check;
import com.eip.modules.customs.domain.model.PackModel.Document;
import com.eip.modules.customs.domain.model.PackModel.Evaluation;
import com.eip.modules.customs.domain.model.PackModel.Header;
import com.eip.modules.customs.domain.model.PackModel.Item;
import com.eip.modules.customs.domain.model.PackModel.PackingList;
import com.eip.modules.customs.domain.port.out.PackPort;
import com.eip.modules.document.api.StoragePort;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import lombok.RequiredArgsConstructor;

/**
 * Packing List parte 2: arquivo no storage (GCS) com OCR (docKind PACKING_LIST) e revisao de sugestoes,
 * download por URL assinada e insights de IA com cache por hash. Externos fora das transacoes.
 */
@Service
@RequiredArgsConstructor
public class PackEnrichmentService {

    static final int MAX_BYTES = 15 * 1024 * 1024;
    static final String OCR_KIND = "PACKING_LIST";

    public record OcrSuggestionView(String campo, String valorAtual, String valorSugerido, int confianca) {
    }

    public record OcrView(int score, boolean needsReview, List<String> discrepancies, List<OcrSuggestionView> sugestoes) {
    }

    public record UploadView(DocumentView documento, OcrView ocr) {
    }

    public record DownloadView(String url, OffsetDateTime expiresAt) {
    }

    public record AlertView(String severity, String message) {
    }

    public record SuggestionView(String field, String suggestion, String reason, String source, int confidence,
            String impact) {
    }

    public record InsightView(int completenessScore, BigDecimal weightDiscrepancyPercent, List<AlertView> alerts,
            List<SuggestionView> suggestions, String executiveSummary, String model, OffsetDateTime generatedAt,
            boolean cached) {
    }

    record Payload(List<SuggestionView> suggestions, String executiveSummary) {
    }

    private final PackPort port;
    private final PackService packs;
    private final StoragePort storage;
    private final OcrExtractionUseCase ocr;
    private final AnalyzeUseCase ai;

    // ------------------------------------------------------------ arquivo + OCR

    public UploadView upload(UUID org, UUID userId, UUID id, String fileName, byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            throw DueException.invalid("Arquivo ausente ou vazio.");
        }
        if (bytes.length > MAX_BYTES) {
            throw DueException.invalid("O arquivo excede o limite de 15 MB.");
        }
        String mime = DueEnrichmentService.detectMime(bytes);
        if (mime == null) {
            throw DueException.invalid("Formato não suportado. Envie PDF, PNG ou JPEG.");
        }
        record Snap(PackingList pl, List<Item> items) {
        }
        Snap snap = port.inTenant(org, () -> {
            PackingList pl = packs.requireEditable(org, id);
            return new Snap(pl, port.items(org, id));
        });
        String safe = safeName(fileName);
        String key = storage.buildKey(org, UUID.randomUUID(), safe);
        String uri = storage.upload(key, bytes, mime);
        OcrView view;
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("storageUri", uri);
        try {
            OcrExtractionView r = ocr.extract(new OcrCommand(uri, mime, OCR_KIND));
            @SuppressWarnings("unchecked")
            Map<String, Object> ex = r.extraction() == null ? Map.of()
                    : DueAiSupport.MAPPER.convertValue(r.extraction(), Map.class);
            List<String> disc = new ArrayList<>(r.discrepancies() == null ? List.of() : r.discrepancies());
            view = new OcrView(r.completenessScore(), r.needsReview(), disc,
                    suggest(snap.pl(), snap.items(), ex, r.completenessScore(), disc));
            summary.put("provider", r.provider());
            summary.put("model", r.model());
        } catch (RuntimeException e) {
            view = new OcrView(0, true, List.of("Falha ao ler a packing list por OCR: " + message(e)
                    + " O arquivo foi salvo; revise os dados manualmente."), List.of());
        }
        summary.put("ocr", view);
        final OcrView ocrView = view;
        String json = json(summary);
        UUID docId = port.inTenant(org, () -> {
            Document d = port.addFile(org, id, key, mime, bytes.length, safe, json);
            port.addEvent(org, id, userId, "Arquivo da packing list anexado", safe, "EIP");
            port.addEvent(org, id, userId, "OCR da packing list", "Score " + ocrView.score() + ", "
                    + ocrView.sugestoes().size() + " sugestão(ões).", "OCR");
            return d.id();
        });
        DocumentView doc = packs.documents(org, id).stream().filter(d -> d.id().equals(docId.toString()))
                .findFirst().orElseThrow();
        return new UploadView(doc, ocrView);
    }

    /**
     * Sugestoes para o numero e, por item (quantidade, peso liquido e bruto), quando o OCR traz o mesmo numero de
     * linhas. O peso total da packing list e sempre a soma dos itens, entao total divergente vira discrepancia.
     */
    static List<OcrSuggestionView> suggest(PackingList pl, List<Item> items, Map<String, Object> ex, int score,
            List<String> disc) {
        List<OcrSuggestionView> out = new ArrayList<>();
        add(out, "packingListNumber", pl.number(), str(ex.get("reference")), score);
        BigDecimal gross = num(ex.get("totalGrossWeightKg"));
        BigDecimal net = num(ex.get("totalNetWeightKg"));
        if (gross != null && pl.totalGrossWeight() != null && gross.compareTo(pl.totalGrossWeight()) != 0) {
            disc.add("Peso bruto total do documento (" + gross.toPlainString() + " kg) difere do calculado pelos itens ("
                    + pl.totalGrossWeight().toPlainString() + " kg).");
        }
        if (net != null && pl.totalNetWeight() != null && net.compareTo(pl.totalNetWeight()) != 0) {
            disc.add("Peso líquido total do documento (" + net.toPlainString() + " kg) difere do calculado pelos itens ("
                    + pl.totalNetWeight().toPlainString() + " kg).");
        }
        if (ex.get("lines") instanceof List<?> lines) {
            if (lines.size() == items.size()) {
                for (int i = 0; i < lines.size(); i++) {
                    if (lines.get(i) instanceof Map<?, ?> l) {
                        Item it = items.get(i);
                        addNum(out, "item[" + i + "].quantity", it.quantity(), num(l.get("quantity")), score);
                        addNum(out, "item[" + i + "].netWeight", it.netWeightKg(), num(l.get("netWeightKg")), score);
                        addNum(out, "item[" + i + "].grossWeight", it.grossWeightKg(), num(l.get("grossWeightKg")),
                                score);
                    }
                }
            } else if (!lines.isEmpty()) {
                disc.add("O documento tem " + lines.size() + " linha(s) e a packing list tem " + items.size()
                        + " item(ns); ajuste os itens manualmente.");
            }
        }
        return out;
    }

    private static void add(List<OcrSuggestionView> out, String campo, String atual, String sugerido, int score) {
        if (sugerido == null || sugerido.isBlank() || norm(atual).equals(norm(sugerido))) {
            return;
        }
        out.add(new OcrSuggestionView(campo, atual, sugerido.trim(), Math.max(0, Math.min(100, score))));
    }

    private static void addNum(List<OcrSuggestionView> out, String campo, BigDecimal atual, BigDecimal sugerido,
            int score) {
        if (sugerido == null || sugerido.signum() < 0 || (atual != null && atual.compareTo(sugerido) == 0)) {
            return;
        }
        out.add(new OcrSuggestionView(campo, atual == null ? null : atual.toPlainString(), sugerido.toPlainString(),
                Math.max(0, Math.min(100, score))));
    }

    public PackingListView applySuggestions(UUID org, UUID userId, UUID id, List<String> campos) {
        if (campos == null || campos.isEmpty()) {
            throw DueException.invalid("Informe ao menos um campo em \"campos\".");
        }
        port.inTenant(org, () -> {
            PackingList pl = packs.requireEditable(org, id);
            Document doc = latestFile(org, id).orElseThrow(() -> DueException.unprocessable("PACK_NO_SUGGESTIONS",
                    "Não há sugestões de OCR pendentes para esta packing list."));
            JsonNode root = parse(doc.ocrSummaryJson());
            Map<String, String> chosen = new LinkedHashMap<>();
            List<JsonNode> remaining = new ArrayList<>();
            for (JsonNode s : root.path("ocr").path("sugestoes")) {
                String campo = s.path("campo").asText();
                if (campos.contains(campo)) {
                    chosen.put(campo, s.path("valorSugerido").asText(null));
                } else {
                    remaining.add(s);
                }
            }
            if (chosen.isEmpty()) {
                throw DueException.unprocessable("PACK_NO_SUGGESTIONS", "Nenhuma sugestão pendente para os campos informados.");
            }
            Header h = header(pl, chosen);
            boolean ok;
            try {
                ok = port.update(org, id, h, pl.status().afterEdit(), pl.version());
            } catch (org.springframework.dao.DuplicateKeyException e) {
                throw new DueException("PACK_DUPLICATE", "Já existe uma packing list com o número " + h.number() + ".",
                        409);
            }
            if (!ok) {
                throw DueException.conflict(
                        "A packing list foi alterada por outro usuário. Recarregue e tente novamente.");
            }
            List<Item> changed = items(port.items(org, id), chosen);
            if (changed != null) {
                port.replaceItems(org, id, changed);
            }
            packs.recompute(org, id);
            ((ObjectNode) root.path("ocr")).set("sugestoes", DueAiSupport.MAPPER.valueToTree(remaining));
            port.updateOcrSummary(org, doc.id(), root.toString());
            port.addEvent(org, id, userId, "Sugestões do OCR aplicadas", String.join(", ", chosen.keySet()), "OCR");
            return null;
        });
        return packs.get(org, id);
    }

    static Header header(PackingList p, Map<String, String> v) {
        return new Header(v.getOrDefault("packingListNumber", p.number()), p.invoiceId(), p.exporterName(),
                p.exporterCnpj(), p.buyerId(), p.buyerName(), p.buyerCountry(), p.portOrigin(), p.portDestination(),
                p.issueDate(), p.observations());
    }

    /** Aplica item[i].quantity / netWeight / grossWeight; devolve null se nenhum item mudou. */
    static List<Item> items(List<Item> items, Map<String, String> v) {
        boolean any = false;
        List<Item> out = new ArrayList<>();
        for (int i = 0; i < items.size(); i++) {
            Item it = items.get(i);
            BigDecimal q = pick(v, "item[" + i + "].quantity", it.quantity());
            BigDecimal n = pick(v, "item[" + i + "].netWeight", it.netWeightKg());
            BigDecimal g = pick(v, "item[" + i + "].grossWeight", it.grossWeightKg());
            if (q != it.quantity() || n != it.netWeightKg() || g != it.grossWeightKg()) {
                any = true;
            }
            out.add(new Item(it.id(), it.productId(), it.productName(), it.description(), it.ncm(), q, it.unit(), n,
                    g, it.packageType(), it.packageCount(), it.dimensions(), it.marks(), it.volumeM3()));
        }
        return any ? out : null;
    }

    private static BigDecimal pick(Map<String, String> v, String key, BigDecimal current) {
        if (!v.containsKey(key)) {
            return current;
        }
        BigDecimal d = dec(v.get(key));
        return d == null ? current : d.setScale(3, RoundingMode.HALF_UP);
    }

    public DownloadView download(UUID org, UUID id) {
        String key = port.inTenant(org, () -> {
            packs.require(org, id);
            return latestFile(org, id).map(Document::storageKey).orElseThrow(() -> new DueException(
                    "PACK_FILE_NOT_FOUND", "Esta packing list ainda não tem arquivo anexado.", 404));
        });
        StoragePort.SignedUrl url = storage.signedDownload(key);
        return new DownloadView(url.url(), url.expiresAt());
    }

    // ------------------------------------------------------------ IA

    record Ctx(PackingList pl, Evaluation ev, String input, String hash) {
    }

    private Ctx context(UUID org, UUID id) {
        return port.inTenant(org, () -> {
            PackingList pl = packs.require(org, id);
            List<Item> items = port.items(org, id);
            Evaluation ev = packs.evaluation(org, pl);
            String input = inputJson(pl, items, ev);
            return new Ctx(pl, ev, input, DueAiSupport.sha256(input));
        });
    }

    public InsightView generateInsight(UUID org, UUID userId, UUID id) {
        Ctx ctx = context(org, id);
        Optional<String[]> saved = port.inTenant(org, () -> port.insight(org, id));
        if (saved.isPresent() && ctx.hash().equals(saved.get()[1])) {
            return view(ctx, readPayload(saved.get()[0]), saved.get()[2], OffsetDateTime.parse(saved.get()[3]), true);
        }
        AnalysisView r = ai.analyze(new AnalyzeCommand("RISK_ANALYSIS", prompt(ctx.input())));
        DueAiSupport.Parsed parsed = DueAiSupport.parseInsight(r.output());
        Payload p = new Payload(parsed.suggestions().stream().map(s -> new SuggestionView(s.field(), s.suggestion(),
                s.reason(), s.source(), s.confidence(), s.impact())).toList(), parsed.executiveSummary());
        String model = r.model();
        return port.inTenant(org, () -> {
            port.saveInsight(org, id, json(p), ctx.hash(), model);
            port.addEvent(org, id, userId, "Insights de IA gerados", p.suggestions().size() + " sugestão(ões).", "IA");
            String[] s = port.insight(org, id).orElseThrow();
            return view(ctx, p, s[2], OffsetDateTime.parse(s[3]), false);
        });
    }

    public InsightView latestInsight(UUID org, UUID id) {
        Ctx ctx = context(org, id);
        String[] s = port.inTenant(org, () -> port.insight(org, id)).orElseThrow(() -> new DueException(
                "PACK_INSIGHT_NOT_FOUND", "Ainda não há insights de IA para esta packing list.", 404));
        return view(ctx, readPayload(s[0]), s[2], OffsetDateTime.parse(s[3]), true);
    }

    private static InsightView view(Ctx ctx, Payload p, String model, OffsetDateTime at, boolean cached) {
        List<AlertView> alerts = new ArrayList<>();
        for (Check k : ctx.ev().checks()) {
            if (!"pass".equals(k.status())) {
                alerts.add(new AlertView(k.severity(), k.message()));
            }
        }
        return new InsightView(ctx.pl().completenessScore(), ctx.pl().weightDiscrepancyPercent(), alerts,
                p.suggestions() == null ? List.of() : p.suggestions(), p.executiveSummary(), model, at, cached);
    }

    static String inputJson(PackingList p, List<Item> items, Evaluation ev) {
        Map<String, Object> in = new LinkedHashMap<>();
        Map<String, Object> h = new LinkedHashMap<>();
        h.put("numero", p.number());
        h.put("status", p.status().name());
        h.put("invoice", p.invoiceNumber());
        h.put("exportador", p.exporterName());
        h.put("comprador", p.buyerName());
        h.put("paisComprador", p.buyerCountry());
        h.put("portoOrigem", p.portOrigin());
        h.put("portoDestino", p.portDestination());
        h.put("emissao", p.issueDate() == null ? null : p.issueDate().toString());
        h.put("totalVolumes", p.totalPackages());
        h.put("pesoBrutoTotalKg", plain(p.totalGrossWeight()));
        h.put("pesoLiquidoTotalKg", plain(p.totalNetWeight()));
        h.put("volumeTotalM3", plain(p.totalVolume()));
        h.put("pesoBrutoInvoiceKg", plain(p.invoiceGrossWeight()));
        h.put("pesoLiquidoInvoiceKg", plain(p.invoiceNetWeight()));
        h.put("divergenciaPesoPercentual", plain(p.weightDiscrepancyPercent()));
        h.put("embarqueVinculado", p.embarqueId() != null);
        in.put("packingList", h);
        List<Map<String, Object>> its = new ArrayList<>();
        for (Item it : items) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("produto", it.productName());
            m.put("descricao", it.description());
            m.put("ncm", it.ncm());
            m.put("quantidade", plain(it.quantity()));
            m.put("unidade", it.unit());
            m.put("pesoLiquidoKg", plain(it.netWeightKg()));
            m.put("pesoBrutoKg", plain(it.grossWeightKg()));
            m.put("tipoEmbalagem", it.packageType());
            m.put("volumes", it.packageCount());
            m.put("dimensoes", it.dimensions());
            m.put("marcas", it.marks());
            its.add(m);
        }
        in.put("itens", its);
        List<Map<String, Object>> checks = new ArrayList<>();
        for (Check k : ev.checks()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("verificacao", k.name());
            m.put("resultado", k.status());
            m.put("severidade", k.severity());
            m.put("mensagem", k.message());
            checks.add(m);
        }
        in.put("validacoesDeterministicas", checks);
        in.put("score", ev.score());
        return json(in);
    }

    static String prompt(String inputJson) {
        return """
                Você é um especialista em documentação de exportação brasileira e em Packing List (romaneio) para \
                embarque e desembaraço. Analise a packing list abaixo, a comparação de pesos com a invoice e as \
                validações determinísticas.
                Responda SOMENTE com um objeto JSON, sem texto fora dele e sem cercas de código, neste formato exato:
                {"bottlenecks":[string],"suggestions":[{"field":string,"suggestion":string,"reason":string,"source":string,"confidence":0-100,"impact":"HIGH|MEDIUM|LOW"}],"rejectionAdjustment":0,"executiveSummary":string}
                Regras:
                - Português do Brasil; no máximo 8 sugestões práticas (ex.: divergência de peso em relação à invoice, \
                tipo e quantidade de volumes, dimensões e marcas, coerência entre itens e invoice).
                - NUNCA invente números de documentos, datas, pesos, dimensões ou valores que não estejam na entrada.
                - "source" deve indicar a base (ex.: "validação determinística", "dados da packing list").
                ENTRADA:
                """ + inputJson;
    }

    static Payload readPayload(String json) {
        try {
            return DueAiSupport.MAPPER.readValue(json, Payload.class);
        } catch (Exception e) {
            throw new DueException("PACK_INSIGHT_CORRUPTED", "O insight salvo está ilegível. Gere novamente.", 500);
        }
    }

    // ------------------------------------------------------------ util

    private Optional<Document> latestFile(UUID org, UUID id) {
        List<Document> files = port.documents(org, id).stream().filter(d -> "ARQUIVO".equals(d.kind())).toList();
        return files.isEmpty() ? Optional.empty() : Optional.of(files.get(files.size() - 1));
    }

    private static JsonNode parse(String json) {
        try {
            return DueAiSupport.MAPPER.readTree(json == null ? "{}" : json);
        } catch (Exception e) {
            return DueAiSupport.MAPPER.createObjectNode();
        }
    }

    static String json(Object o) {
        try {
            return DueAiSupport.MAPPER.writeValueAsString(o);
        } catch (Exception e) {
            throw new IllegalStateException("Falha ao serializar JSON", e);
        }
    }

    private static String plain(BigDecimal v) {
        return v == null ? null : v.toPlainString();
    }

    private static BigDecimal dec(String s) {
        try {
            return s == null ? null : new BigDecimal(s.trim());
        } catch (NumberFormatException e) {
            throw DueException.invalid("Valor sugerido inválido: " + s);
        }
    }

    private static BigDecimal num(Object o) {
        if (o == null) {
            return null;
        }
        try {
            return new BigDecimal(o.toString().trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String str(Object o) {
        if (o == null) {
            return null;
        }
        String s = o.toString().trim();
        return s.isEmpty() || "null".equalsIgnoreCase(s) ? null : s;
    }

    private static String norm(String s) {
        return s == null ? "" : s.trim().toLowerCase(Locale.ROOT);
    }

    private static String safeName(String name) {
        String n = name == null || name.isBlank() ? "packing-list" : name.replaceAll("[\\\\/]", "_");
        n = n.replaceAll("[^A-Za-z0-9._-]", "_");
        return n.length() > 120 ? n.substring(n.length() - 120) : n;
    }

    private static String message(RuntimeException e) {
        return e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
    }

}
