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
import com.eip.modules.customs.application.InvViews.InvoiceRelatedDocView;
import com.eip.modules.customs.application.InvViews.InvoiceView;
import com.eip.modules.customs.domain.model.DueException;
import com.eip.modules.customs.domain.model.InvModel.Check;
import com.eip.modules.customs.domain.model.InvModel.Document;
import com.eip.modules.customs.domain.model.InvModel.Evaluation;
import com.eip.modules.customs.domain.model.InvModel.Header;
import com.eip.modules.customs.domain.model.InvModel.Invoice;
import com.eip.modules.customs.domain.model.InvModel.Item;
import com.eip.modules.customs.domain.model.InvStatus;
import com.eip.modules.customs.domain.port.out.InvPort;
import com.eip.modules.document.api.StoragePort;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import lombok.RequiredArgsConstructor;

/**
 * Commercial Invoice parte 2: arquivo no storage (GCS) com OCR (docKind COMMERCIAL_INVOICE) e revisao de
 * sugestoes, download por URL assinada e insights de IA com cache por hash. Externos fora das transacoes.
 */
@Service
@RequiredArgsConstructor
public class InvEnrichmentService {

    static final int MAX_BYTES = 15 * 1024 * 1024;
    static final String OCR_KIND = "COMMERCIAL_INVOICE";

    public record OcrSuggestionView(String campo, String valorAtual, String valorSugerido, int confianca) {
    }

    public record OcrView(int score, boolean needsReview, List<String> discrepancies, List<OcrSuggestionView> sugestoes) {
    }

    public record UploadView(InvoiceRelatedDocView documento, OcrView ocr) {
    }

    public record DownloadView(String url, OffsetDateTime expiresAt) {
    }

    public record AlertView(String severity, String message) {
    }

    public record SuggestionView(String field, String suggestion, String reason, String source, int confidence,
            String impact) {
    }

    public record InsightView(int docScore, int rejectionProbability, List<AlertView> alerts,
            List<SuggestionView> suggestions, String executiveSummary, String model, OffsetDateTime generatedAt,
            boolean cached) {
    }

    record Payload(List<SuggestionView> suggestions, String executiveSummary) {
    }

    private final InvPort port;
    private final InvService invoices;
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
        record Snap(Invoice inv, List<Item> items) {
        }
        Snap snap = port.inTenant(org, () -> {
            Invoice inv = invoices.requireEditable(org, id);
            return new Snap(inv, port.items(org, id));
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
                    suggest(snap.inv(), snap.items(), ex, r.completenessScore(), disc));
            summary.put("provider", r.provider());
            summary.put("model", r.model());
        } catch (RuntimeException e) {
            view = new OcrView(0, true, List.of("Falha ao ler a invoice por OCR: " + message(e)
                    + " O arquivo foi salvo; revise os dados manualmente."), List.of());
        }
        summary.put("ocr", view);
        final OcrView ocrView = view;
        String json = json(summary);
        UUID docId = port.inTenant(org, () -> {
            Document d = port.addFile(org, id, key, mime, bytes.length, safe, json);
            port.addEvent(org, id, userId, "Arquivo da invoice anexado", safe, "EIP");
            port.addEvent(org, id, userId, "OCR da invoice", "Score " + ocrView.score() + ", "
                    + ocrView.sugestoes().size() + " sugestão(ões).", "OCR");
            return d.id();
        });
        InvoiceRelatedDocView doc = invoices.documents(org, id).stream().filter(d -> d.id().equals(docId.toString()))
                .findFirst().orElseThrow();
        return new UploadView(doc, ocrView);
    }

    /**
     * Sugestoes para numero, moeda e incoterm; por item (quantidade e preco) quando o OCR traz o mesmo numero de
     * linhas. Total divergente vira discrepancia (o total e calculado pelos itens).
     */
    static List<OcrSuggestionView> suggest(Invoice inv, List<Item> items, Map<String, Object> ex, int score,
            List<String> disc) {
        List<OcrSuggestionView> out = new ArrayList<>();
        add(out, "invoiceNumber", inv.invoiceNumber(), str(ex.get("invoiceNumber")), score);
        add(out, "currency", inv.currency(), upper(str(ex.get("currency"))), score);
        add(out, "incoterm", inv.incoterm(), upper(str(ex.get("incoterm"))), score);
        BigDecimal total = num(ex.get("totalAmount"));
        if (total != null && inv.totalValue() != null && total.compareTo(inv.totalValue()) != 0) {
            disc.add("Total do documento (" + total.toPlainString() + ") difere do total calculado pelos itens ("
                    + inv.totalValue().toPlainString() + ").");
        }
        if (ex.get("lines") instanceof List<?> lines) {
            if (lines.size() == items.size()) {
                for (int i = 0; i < lines.size(); i++) {
                    if (lines.get(i) instanceof Map<?, ?> l) {
                        Item it = items.get(i);
                        addNum(out, "item[" + i + "].quantity", it.quantity(), num(l.get("quantity")), score);
                        addNum(out, "item[" + i + "].unitPrice", it.unitPrice(), num(l.get("unitPrice")), score);
                    }
                }
            } else if (!lines.isEmpty()) {
                disc.add("O documento tem " + lines.size() + " linha(s) e a invoice tem " + items.size()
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
    public InvoiceView applySuggestions(UUID org, UUID userId, UUID id, List<String> campos) {
        if (campos == null || campos.isEmpty()) {
            throw DueException.invalid("Informe ao menos um campo em \"campos\".");
        }
        port.inTenant(org, () -> {
            Invoice inv = invoices.requireEditable(org, id);
            Document doc = latestFile(org, id).orElseThrow(() -> DueException.unprocessable("INV_NO_SUGGESTIONS",
                    "Não há sugestões de OCR pendentes para esta invoice."));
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
                throw DueException.unprocessable("INV_NO_SUGGESTIONS", "Nenhuma sugestão pendente para os campos informados.");
            }
            Header h = header(inv, chosen);
            InvStatus next = switch (inv.status()) {
                case VALIDADA, APROVADA, GERADA -> InvStatus.EDITADA;
                default -> inv.status();
            };
            boolean ok;
            try {
                ok = port.update(org, id, h, next, inv.version());
            } catch (org.springframework.dao.DuplicateKeyException e) {
                throw new DueException("INV_DUPLICATE", "Já existe uma invoice com o número " + h.invoiceNumber() + ".",
                        409);
            }
            if (!ok) {
                throw DueException.conflict("A invoice foi alterada por outro usuário. Recarregue e tente novamente.");
            }
            List<Item> items = port.items(org, id);
            List<Item> changed = items(items, chosen);
            if (changed != null) {
                port.replaceItems(org, id, changed);
            }
            invoices.recompute(org, id);
            ((ObjectNode) root.path("ocr")).set("sugestoes", DueAiSupport.MAPPER.valueToTree(remaining));
            port.updateOcrSummary(org, doc.id(), root.toString());
            port.addEvent(org, id, userId, "Sugestões do OCR aplicadas", String.join(", ", chosen.keySet()), "OCR");
            return null;
        });
        return invoices.get(org, id);
    }

    static Header header(Invoice i, Map<String, String> v) {
        return new Header(v.getOrDefault("invoiceNumber", i.invoiceNumber()), i.exporterName(), i.exporterCnpj(),
                i.buyerId(), i.buyerName(), i.buyerAddress(), i.buyerCountry(), i.portOrigin(), i.portDestination(),
                v.getOrDefault("incoterm", i.incoterm()), i.paymentMethod(), i.saleCondition(),
                v.getOrDefault("currency", i.currency()), i.exchangeRate(), i.exchangeRateDate(),
                i.exchangeRateSource(), i.issueDate(), i.freight(), i.insurance(), i.discount(), i.otherExpenses(),
                i.contractNumber(), i.exportId(), i.dueId(), i.packingListNumber());
    }

    /** Aplica item[i].quantity / item[i].unitPrice; devolve null se nenhum item mudou. */
    static List<Item> items(List<Item> items, Map<String, String> v) {
        boolean any = false;
        List<Item> out = new ArrayList<>();
        for (int i = 0; i < items.size(); i++) {
            Item it = items.get(i);
            BigDecimal q = v.containsKey("item[" + i + "].quantity") ? dec(v.get("item[" + i + "].quantity")) : it.quantity();
            BigDecimal p = v.containsKey("item[" + i + "].unitPrice") ? dec(v.get("item[" + i + "].unitPrice")) : it.unitPrice();
            if (q != it.quantity() || p != it.unitPrice()) {
                any = true;
            }
            BigDecimal total = q == null || p == null ? it.totalValue() : q.multiply(p).setScale(2, RoundingMode.HALF_UP);
            out.add(new Item(it.id(), it.productId(), it.productName(), it.commercialDescription(),
                    it.technicalDescription(), it.ncm(), q, it.unit(), it.netWeightKg(), it.grossWeightKg(), p, total,
                    it.countryOrigin(), it.lot()));
        }
        return any ? out : null;
    }

    public DownloadView download(UUID org, UUID id) {
        String key = port.inTenant(org, () -> {
            invoices.require(org, id);
            return latestFile(org, id).map(Document::storageKey).orElseThrow(() -> new DueException(
                    "INV_FILE_NOT_FOUND", "Esta invoice ainda não tem arquivo anexado.", 404));
        });
        StoragePort.SignedUrl url = storage.signedDownload(key);
        return new DownloadView(url.url(), url.expiresAt());
    }
    // ------------------------------------------------------------ IA

    record Ctx(Evaluation ev, String input, String hash) {
    }

    private Ctx context(UUID org, UUID id) {
        return port.inTenant(org, () -> {
            Invoice inv = invoices.require(org, id);
            List<Item> items = port.items(org, id);
            Evaluation ev = invoices.evaluation(org, inv);
            String input = inputJson(inv, items, ev);
            return new Ctx(ev, input, DueAiSupport.sha256(input));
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
                "INV_INSIGHT_NOT_FOUND", "Ainda não há insights de IA para esta invoice.", 404));
        return view(ctx, readPayload(s[0]), s[2], OffsetDateTime.parse(s[3]), true);
    }

    private static InsightView view(Ctx ctx, Payload p, String model, OffsetDateTime at, boolean cached) {
        List<AlertView> alerts = new ArrayList<>();
        for (Check k : ctx.ev().checks()) {
            if (!"pass".equals(k.status())) {
                alerts.add(new AlertView(k.severity(), k.message()));
            }
        }
        return new InsightView(ctx.ev().score(), ctx.ev().rejectionProbability(), alerts,
                p.suggestions() == null ? List.of() : p.suggestions(), p.executiveSummary(), model, at, cached);
    }

    static String inputJson(Invoice i, List<Item> items, Evaluation ev) {
        Map<String, Object> in = new LinkedHashMap<>();
        Map<String, Object> h = new LinkedHashMap<>();
        h.put("numero", i.invoiceNumber());
        h.put("status", i.status().name());
        h.put("exportador", i.exporterName());
        h.put("comprador", i.buyerName());
        h.put("enderecoComprador", i.buyerAddress());
        h.put("paisComprador", i.buyerCountry());
        h.put("portoOrigem", i.portOrigin());
        h.put("portoDestino", i.portDestination());
        h.put("incoterm", i.incoterm());
        h.put("formaPagamento", i.paymentMethod());
        h.put("condicaoVenda", i.saleCondition());
        h.put("moeda", i.currency());
        h.put("taxaCambio", plain(i.exchangeRate()));
        h.put("fonteCambio", i.exchangeRateSource());
        h.put("emissao", i.issueDate() == null ? null : i.issueDate().toString());
        h.put("frete", plain(i.freight()));
        h.put("seguro", plain(i.insurance()));
        h.put("desconto", plain(i.discount()));
        h.put("outrasDespesas", plain(i.otherExpenses()));
        h.put("total", plain(i.totalValue()));
        h.put("vinculadaExportacao", i.exportId() != null);
        h.put("vinculadaDue", i.dueId() != null);
        in.put("invoice", h);
        List<Map<String, Object>> its = new ArrayList<>();
        for (Item it : items) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("produto", it.productName());
            m.put("descricaoComercial", it.commercialDescription());
            m.put("ncm", it.ncm());
            m.put("quantidade", plain(it.quantity()));
            m.put("unidade", it.unit());
            m.put("precoUnitario", plain(it.unitPrice()));
            m.put("pesoLiquidoKg", plain(it.netWeightKg()));
            m.put("pesoBrutoKg", plain(it.grossWeightKg()));
            m.put("paisOrigem", it.countryOrigin());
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
                Você é um especialista em documentação de exportação brasileira e em Commercial Invoice para \
                desembaraço no destino. Analise a invoice abaixo e as validações determinísticas.
                Responda SOMENTE com um objeto JSON, sem texto fora dele e sem cercas de código, neste formato exato:
                {"bottlenecks":[string],"suggestions":[{"field":string,"suggestion":string,"reason":string,"source":string,"confidence":0-100,"impact":"HIGH|MEDIUM|LOW"}],"rejectionAdjustment":0,"executiveSummary":string}
                Regras:
                - Português do Brasil; no máximo 8 sugestões práticas (ex.: descrição comercial em inglês, coerência \
                incoterm × frete/seguro, dados do comprador, condições de pagamento).
                - NUNCA invente números de documentos, datas, normas, taxas de câmbio ou valores que não estejam na entrada.
                - "source" deve indicar a base (ex.: "validação determinística", "dados da invoice").
                ENTRADA:
                """ + inputJson;
    }
    static Payload readPayload(String json) {
        try {
            return DueAiSupport.MAPPER.readValue(json, Payload.class);
        } catch (Exception e) {
            throw new DueException("INV_INSIGHT_CORRUPTED", "O insight salvo está ilegível. Gere novamente.", 500);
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

    private static String upper(String s) {
        return s == null ? null : s.trim().toUpperCase(Locale.ROOT);
    }

    private static String norm(String s) {
        return s == null ? "" : s.trim().toLowerCase(Locale.ROOT);
    }

    private static String safeName(String name) {
        String n = name == null || name.isBlank() ? "invoice" : name.replaceAll("[\\\\/]", "_");
        n = n.replaceAll("[^A-Za-z0-9._-]", "_");
        return n.length() > 120 ? n.substring(n.length() - 120) : n;
    }

    private static String message(RuntimeException e) {
        return e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
    }

}