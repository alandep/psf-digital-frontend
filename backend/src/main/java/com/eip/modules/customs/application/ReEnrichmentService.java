package com.eip.modules.customs.application;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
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
import com.eip.modules.customs.application.DueViews.DueCommand;
import com.eip.modules.customs.application.DueViews.DueView;
import com.eip.modules.customs.application.ReImportParser.ParsedRe;
import com.eip.modules.customs.application.ReImportParser.Result;
import com.eip.modules.customs.application.ReViews.ConvertResultView;
import com.eip.modules.customs.application.ReViews.ImportErrorView;
import com.eip.modules.customs.application.ReViews.ImportResultView;
import com.eip.modules.customs.application.ReViews.ReInsightPayload;
import com.eip.modules.customs.application.ReViews.ReInsightView;
import com.eip.modules.customs.application.ReViews.ReSuggestionView;
import com.eip.modules.customs.application.ReViews.ReView;
import com.eip.modules.customs.domain.model.DueException;
import com.eip.modules.customs.domain.model.ReModel.Divergence;
import com.eip.modules.customs.domain.model.ReModel.Evaluation;
import com.eip.modules.customs.domain.model.ReModel.Insight;
import com.eip.modules.customs.domain.model.ReModel.Item;
import com.eip.modules.customs.domain.model.ReModel.Re;
import com.eip.modules.customs.domain.model.ReStatus;
import com.eip.modules.customs.domain.port.out.RePort;
import com.eip.modules.document.api.StoragePort;

import lombok.RequiredArgsConstructor;
/**
 * RE parte 2: importacao (CSV/JSON do ERP ou documento via storage + OCR), conversao em DU-E rascunho e
 * insights de IA com cache por hash. Chamadas externas (storage, OCR, IA) ficam fora das transacoes.
 */
@Service
@RequiredArgsConstructor
public class ReEnrichmentService {

    static final int MAX_BYTES = 15 * 1024 * 1024;
    static final String OCR_KIND = "REGISTRO_EXPORTACAO";

    private final RePort port;
    private final ReService re;
    private final DueService due;
    private final StoragePort storage;
    private final OcrExtractionUseCase ocr;
    private final AnalyzeUseCase ai;

    // ------------------------------------------------------------ importacao

    public String csvTemplate() {
        return ReImportParser.csvTemplate();
    }

    public ImportResultView importFile(UUID org, UUID userId, String fileName, byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            throw DueException.invalid("Arquivo ausente ou vazio.");
        }
        if (bytes.length > MAX_BYTES) {
            throw DueException.invalid("O arquivo excede o limite de 15 MB.");
        }
        String name = fileName == null ? "" : fileName.toLowerCase(Locale.ROOT);
        String mime = DueEnrichmentService.detectMime(bytes);
        if (mime != null) {
            return importDocument(org, userId, fileName, bytes, mime);
        }
        if (name.endsWith(".xlsx") || name.endsWith(".xls")) {
            throw DueException.unprocessable("RE_FORMAT_UNSUPPORTED",
                    "Planilha Excel ainda não é suportada. Salve como CSV (separador ;) ou use JSON.");
        }
        Result parsed = looksLikeJson(bytes) ? ReImportParser.parseJson(bytes) : ReImportParser.parseCsv(bytes);
        return persist(org, userId, parsed, "ARQUIVO_ERP", null);
    }
    private ImportResultView importDocument(UUID org, UUID userId, String fileName, byte[] bytes, String mime) {
        UUID docId = UUID.randomUUID();
        String safe = safeName(fileName);
        String key = storage.buildKey(org, docId, safe);
        String uri = storage.upload(key, bytes, mime);
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("storageKey", key);
        summary.put("storageUri", uri);
        summary.put("fileName", safe);
        summary.put("mediaType", mime);
        summary.put("sizeBytes", bytes.length);
        ParsedRe parsed;
        try {
            OcrExtractionView r = ocr.extract(new OcrCommand(uri, mime, OCR_KIND));
            @SuppressWarnings("unchecked")
            Map<String, Object> ex = r.extraction() == null ? Map.of()
                    : DueAiSupport.MAPPER.convertValue(r.extraction(), Map.class);
            parsed = ReImportParser.fromOcr(ex);
            summary.put("score", r.completenessScore());
            summary.put("needsReview", r.needsReview());
            summary.put("discrepancies", r.discrepancies());
            summary.put("provider", r.provider());
            summary.put("model", r.model());
        } catch (RuntimeException e) {
            return new ImportResultView(List.of(), List.of(new ImportErrorView(1,
                    "Não foi possível ler o documento por OCR: " + message(e) + " Tente novamente ou envie CSV/JSON.")));
        }
        Result result = new Result(List.of(parsed), List.of());
        return persist(org, userId, result, "DOCUMENTO_OCR", new DocRef(key, json(summary)));
    }

    private record DocRef(String storageKey, String summaryJson) {
    }

    private ImportResultView persist(UUID org, UUID userId, Result parsed, String source, DocRef doc) {
        List<ImportErrorView> errors = new ArrayList<>();
        parsed.errors().forEach(e -> errors.add(new ImportErrorView(e.linha(), e.mensagem())));
        List<ReView> created = new ArrayList<>();
        for (ParsedRe p : parsed.res()) {
            try {
                created.add(port.inTenant(org, () -> {
                    String number = p.header().reNumber();
                    if (number != null && !number.isBlank() && port.reNumberExists(org, number.trim())) {
                        throw new DueException("RE_DUPLICATE", "Já existe um RE com o número " + number.trim() + ".",
                                409);
                    }
                    Re saved = port.insertImported(org, userId, p.header(), source);
                    if (!p.items().isEmpty()) {
                        port.replaceItems(org, saved.id(), p.items());
                    }
                    if (doc != null) {
                        port.addDocument(org, saved.id(), "REGISTRO_EXPORTACAO", saved.reNumber(), "VALID",
                                doc.storageKey(), doc.summaryJson());
                    }
                    port.addEvent(org, saved.id(), userId, "RE importado", "DOCUMENTO_OCR".equals(source)
                            ? "Importado de documento digitalizado (OCR)." : "Importado de arquivo do ERP.");
                    Evaluation ev = re.evaluate(org, saved);
                    port.saveEvaluation(org, saved.id(), ReStatus.IMPORTADO, ev.migrationScore(),
                            ev.consistencyScore());
                    return ReService.toView(re.require(org, saved.id()));
                }));
            } catch (DueException e) {
                errors.add(new ImportErrorView(p.line(), e.getMessage()));
            } catch (RuntimeException e) {
                errors.add(new ImportErrorView(p.line(), "Falha ao gravar o RE: " + message(e)));
            }
        }
        return new ImportResultView(created, errors);
    }
    // ------------------------------------------------------------ conversao em DU-E

    public ConvertResultView convert(UUID org, UUID userId, String ip, UUID id) {
        return port.inTenant(org, () -> {
            Re r = re.require(org, id);
            if (r.status() != ReStatus.VALIDADO) {
                throw DueException.unprocessable("RE_NOT_VALIDATED",
                        "Só é possível converter um RE validado. Valide o RE antes de converter.");
            }
            List<Item> items = port.items(org, id);
            Evaluation ev = re.evaluate(org, r);
            if (ev.divergences().stream().anyMatch(d -> "HIGH".equals(d.severity()))) {
                throw DueException.unprocessable("RE_HIGH_DIVERGENCE",
                        "O RE tem divergências de severidade alta. Corrija e valide novamente antes de converter.");
            }
            DueView created = due.create(org, userId, ip, new DueCommand(r.exporterName(), r.exporterCnpj(),
                    r.clientName(), r.destinationCountry(), r.portOrigin(), null, r.incoterm(), r.transportMode(),
                    null, null, r.currency(), r.totalValue(), null));
            UUID dueId = UUID.fromString(created.id());
            if (!items.isEmpty()) {
                due.replaceItems(org, userId, ip, dueId, items.stream().map(ReEnrichmentService::dueItem).toList());
            }
            port.linkDue(org, id, dueId);
            port.addEvent(org, id, userId, "RE convertido em DU-E", "DU-E rascunho " + created.dueNumber()
                    + " criada a partir do RE " + r.reNumber() + ".");
            return new ConvertResultView(ReService.toView(re.require(org, id)), created.id(), created.dueNumber());
        });
    }

    private static DueViews.ItemCommand dueItem(Item i) {
        BigDecimal qty = i.quantity();
        BigDecimal unitPrice = qty != null && qty.signum() > 0 && i.value() != null
                ? i.value().divide(qty, 4, java.math.RoundingMode.HALF_UP) : BigDecimal.ZERO;
        return new DueViews.ItemCommand(i.productName(), i.ncm(), qty, i.unit(), unitPrice, i.value(),
                i.netWeightKg(), i.grossWeightKg(), i.lot() == null || i.lot().isBlank() ? List.of() : List.of(i.lot()));
    }
    // ------------------------------------------------------------ IA

    public ReInsightView generateInsight(UUID org, UUID userId, UUID id) {
        record Ctx(String input, String hash, Optional<Insight> saved, Evaluation ev) {
        }
        Ctx ctx = port.inTenant(org, () -> {
            Re r = re.require(org, id);
            List<Item> items = port.items(org, id);
            Evaluation ev = re.evaluate(org, r);
            String input = inputJson(r, items, ev);
            return new Ctx(input, DueAiSupport.sha256(input), port.insight(org, id), ev);
        });
        if (ctx.saved().isPresent() && ctx.hash().equals(ctx.saved().get().inputHash())) {
            Insight s = ctx.saved().get();
            return view(readPayload(s.payloadJson()), s.model(), s.generatedAt(), true);
        }
        AnalysisView r = ai.analyze(new AnalyzeCommand("RISK_ANALYSIS", prompt(ctx.input())));
        DueAiSupport.Parsed parsed = DueAiSupport.parseInsight(r.output());
        List<ReSuggestionView> suggestions = parsed.suggestions().stream().map(s -> new ReSuggestionView(s.field(),
                s.suggestion(), s.reason(), s.source(), s.confidence())).toList();
        ReInsightPayload payload = new ReInsightPayload(ctx.ev().migrationScore(), ctx.ev().consistencyScore(),
                readiness(ctx.ev()), suggestions, parsed.executiveSummary());
        String model = r.model();
        return port.inTenant(org, () -> {
            port.saveInsight(org, id, json(payload), ctx.hash(), model);
            port.addEvent(org, id, userId, "Insights de IA gerados", suggestions.size() + " sugestão(ões).");
            Insight saved = port.insight(org, id).orElseThrow();
            return view(payload, saved.model(), saved.generatedAt(), false);
        });
    }

    public ReInsightView latestInsight(UUID org, UUID id) {
        return port.inTenant(org, () -> {
            re.require(org, id);
            Insight in = port.insight(org, id).orElseThrow(() -> new DueException("RE_INSIGHT_NOT_FOUND",
                    "Ainda não há insights de IA para este RE.", 404));
            return view(readPayload(in.payloadJson()), in.model(), in.generatedAt(), true);
        });
    }

    /** READY: sem HIGH e migracao >= 80; NOT_READY: com HIGH; senao NEEDS_REVIEW. */
    static String readiness(Evaluation ev) {
        boolean high = ev.divergences().stream().anyMatch(d -> "HIGH".equals(d.severity()));
        if (high) {
            return "NOT_READY";
        }
        return ev.migrationScore() >= 80 ? "READY" : "NEEDS_REVIEW";
    }
    static String inputJson(Re r, List<Item> items, Evaluation ev) {
        Map<String, Object> in = new LinkedHashMap<>();
        Map<String, Object> h = new LinkedHashMap<>();
        h.put("numero", r.reNumber());
        h.put("status", r.status().name());
        h.put("dataOriginal", r.originalDate() == null ? null : r.originalDate().toString());
        h.put("exportador", r.exporterName());
        h.put("cnpjExportador", r.exporterCnpj());
        h.put("cliente", r.clientName());
        h.put("paisDestino", r.destinationCountry());
        h.put("incoterm", r.incoterm());
        h.put("portoOrigem", r.portOrigin());
        h.put("modal", r.transportMode());
        h.put("naturezaOperacao", r.operationNature());
        h.put("moeda", r.currency());
        h.put("valorTotal", r.totalValue() == null ? null : r.totalValue().toPlainString());
        in.put("re", h);
        List<Map<String, Object>> its = new ArrayList<>();
        for (Item i : items) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("produto", i.productName());
            m.put("ncm", i.ncm());
            m.put("quantidade", i.quantity() == null ? null : i.quantity().toPlainString());
            m.put("unidade", i.unit());
            m.put("valor", i.value() == null ? null : i.value().toPlainString());
            m.put("pesoLiquidoKg", i.netWeightKg() == null ? null : i.netWeightKg().toPlainString());
            m.put("pesoBrutoKg", i.grossWeightKg() == null ? null : i.grossWeightKg().toPlainString());
            its.add(m);
        }
        in.put("itens", its);
        List<Map<String, Object>> div = new ArrayList<>();
        for (Divergence d : ev.divergences()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("campo", d.field());
            m.put("valorRe", d.reValue());
            m.put("valorAtual", d.currentValue());
            m.put("severidade", d.severity());
            m.put("sugestao", d.suggestion());
            div.add(m);
        }
        in.put("divergenciasDeterministicas", div);
        in.put("scoreMigracao", ev.migrationScore());
        in.put("scoreConsistencia", ev.consistencyScore());
        return json(in);
    }

    static String prompt(String inputJson) {
        return """
                Você é um analista de comércio exterior brasileiro migrando um Registro de Exportação (RE) legado \
                do Siscomex para a DU-E do Portal Único. Analise o RE abaixo e as divergências determinísticas já \
                calculadas contra os cadastros atuais da empresa.
                Responda SOMENTE com um objeto JSON, sem texto fora dele e sem cercas de código, neste formato exato:
                {"bottlenecks":[string],"suggestions":[{"field":string,"suggestion":string,"reason":string,"source":string,"confidence":0-100,"impact":"HIGH|MEDIUM|LOW"}],"rejectionAdjustment":0,"executiveSummary":string}
                Regras:
                - Português do Brasil; no máximo 8 gargalos e 8 sugestões focadas em preparar a conversão para DU-E.
                - NUNCA invente números de documentos, datas, normas, NCMs, certificados ou valores que não estejam na entrada.
                - "source" deve indicar a base (ex.: "divergência determinística", "dados do RE").
                ENTRADA:
                """ + inputJson;
    }

    static ReInsightView view(ReInsightPayload p, String model, OffsetDateTime at, boolean cached) {
        return new ReInsightView(p.migrationScore(), p.consistencyScore(), p.conversionReadiness(),
                p.suggestions() == null ? List.of() : p.suggestions(), p.executiveSummary(), model, at, cached);
    }

    static ReInsightPayload readPayload(String json) {
        try {
            return DueAiSupport.MAPPER.readValue(json, ReInsightPayload.class);
        } catch (Exception e) {
            throw new DueException("RE_INSIGHT_CORRUPTED", "O insight salvo está ilegível. Gere novamente.", 500);
        }
    }

    private static boolean looksLikeJson(byte[] b) {
        String s = new String(b, 0, Math.min(b.length, 64), StandardCharsets.UTF_8).replace("\uFEFF", "").trim();
        return s.startsWith("[") || s.startsWith("{");
    }

    private static String safeName(String name) {
        String n = name == null || name.isBlank() ? "re" : name.replaceAll("[\\\\/]", "_");
        n = n.replaceAll("[^A-Za-z0-9._-]", "_");
        return n.length() > 120 ? n.substring(n.length() - 120) : n;
    }

    private static String message(RuntimeException e) {
        return e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
    }

    static String json(Object o) {
        try {
            return DueAiSupport.MAPPER.writeValueAsString(o);
        } catch (Exception e) {
            throw new IllegalStateException("Falha ao serializar JSON", e);
        }
    }
}