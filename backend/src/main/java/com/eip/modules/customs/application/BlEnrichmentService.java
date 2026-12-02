package com.eip.modules.customs.application;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.Normalizer;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import com.eip.modules.ai.domain.port.in.AnalyzeUseCase;
import com.eip.modules.ai.domain.port.in.AnalyzeUseCase.AnalysisView;
import com.eip.modules.ai.domain.port.in.AnalyzeUseCase.AnalyzeCommand;
import com.eip.modules.ai.domain.port.in.OcrExtractionUseCase;
import com.eip.modules.ai.domain.port.in.OcrExtractionUseCase.OcrCommand;
import com.eip.modules.ai.domain.port.in.OcrExtractionUseCase.OcrExtractionView;
import com.eip.modules.customs.application.BlViews.BillOfLadingView;
import com.eip.modules.customs.application.BlViews.DocumentView;
import com.eip.modules.customs.domain.model.BlModel.BillOfLading;
import com.eip.modules.customs.domain.model.BlModel.Check;
import com.eip.modules.customs.domain.model.BlModel.Document;
import com.eip.modules.customs.domain.model.BlModel.Evaluation;
import com.eip.modules.customs.domain.model.BlModel.Header;
import com.eip.modules.customs.domain.model.BlType;
import com.eip.modules.customs.domain.model.BlValidator;
import com.eip.modules.customs.domain.model.DueException;
import com.eip.modules.customs.domain.port.out.BlPort;
import com.eip.modules.customs.domain.port.out.BlPort.Named;
import com.eip.modules.customs.domain.port.out.BlPort.RegistryKind;
import com.eip.modules.document.api.StoragePort;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import lombok.RequiredArgsConstructor;

/**
 * Bill of Lading parte 2: arquivo no storage (GCS) com OCR (docKind BILL_OF_LADING) e revisao de sugestoes,
 * download por URL assinada e insights de IA com cache por hash. Externos fora das transacoes. Nomes de
 * partes, navio e portos lidos so viram sugestao quando casam com o cadastro; senao viram discrepancia.
 */
@Service
@RequiredArgsConstructor
public class BlEnrichmentService {

    static final int MAX_BYTES = 15 * 1024 * 1024;
    static final String OCR_KIND = "BILL_OF_LADING";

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

    public record InsightView(int complianceScore, List<AlertView> alerts, List<SuggestionView> suggestions,
            String executiveSummary, String model, OffsetDateTime generatedAt, boolean cached) {
    }

    record Payload(List<SuggestionView> suggestions, String executiveSummary) {
    }

    /** Nomes do cadastro usados para casar partes, navio e portos lidos pelo OCR. */
    record Registry(List<String> parties, List<String> vessels, List<String> ports) {
    }

    private final BlPort port;
    private final BlService bls;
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
        record Snap(BillOfLading bl, Registry reg) {
        }
        Snap snap = port.inTenant(org, () -> {
            BillOfLading b = requireEditable(org, id);
            return new Snap(b, registry(org));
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
                    suggest(snap.bl(), ex, snap.reg(), r.completenessScore(), disc));
            summary.put("provider", r.provider());
            summary.put("model", r.model());
        } catch (RuntimeException e) {
            view = new OcrView(0, true, List.of("Falha ao ler o BL por OCR: " + message(e)
                    + " O arquivo foi salvo; revise os dados manualmente."), List.of());
        }
        summary.put("ocr", view);
        final OcrView ocrView = view;
        String json = json(summary);
        UUID docId = port.inTenant(org, () -> {
            Document d = port.addFile(org, id, key, mime, bytes.length, safe, json);
            port.addEvent(org, id, userId, "Arquivo do BL anexado", safe, "EIP");
            port.addEvent(org, id, userId, "OCR do BL", "Score " + ocrView.score() + ", "
                    + ocrView.sugestoes().size() + " sugestão(ões).", "OCR");
            return d.id();
        });
        DocumentView doc = bls.documents(org, id).stream().filter(d -> d.id().equals(docId.toString()))
                .findFirst().orElseThrow();
        return new UploadView(doc, ocrView);
    }

    private Registry registry(UUID org) {
        List<String> parties = new ArrayList<>();
        port.registry(org, RegistryKind.CUSTOMER).forEach(n -> parties.add(n.name()));
        port.registry(org, RegistryKind.LEGAL_ENTITY).forEach(n -> parties.add(n.name()));
        List<String> vessels = port.registry(org, RegistryKind.VESSEL).stream().map(Named::name).toList();
        List<String> ports = port.registry(org, RegistryKind.PORT).stream().map(Named::name).toList();
        return new Registry(parties, vessels, ports);
    }

    /**
     * Sugestoes escalares (aplicaveis direto) e de nomes (so quando casam com o cadastro; o nome sugerido e o
     * canonico do cadastro). Nome lido que nao casa vira discrepancia e nao e aplicado.
     */
    static List<OcrSuggestionView> suggest(BillOfLading b, Map<String, Object> ex, Registry reg, int score,
            List<String> disc) {
        List<OcrSuggestionView> out = new ArrayList<>();
        int conf = Math.max(0, Math.min(100, score));
        addText(out, "blNumber", b.number(), str(ex.get("blNumber")), conf);
        String type = str(ex.get("type"));
        if (type != null && isOneOf(type.toUpperCase(Locale.ROOT), "OBL", "SWB", "TBL")) {
            addText(out, "type", b.type().name(), type.toUpperCase(Locale.ROOT), conf);
        }
        addName(out, disc, "shipper", "Shipper", b.shipper(), str(ex.get("shipper")), reg.parties(), conf);
        addName(out, disc, "consignee", "Consignee", b.consignee(), str(ex.get("consignee")), reg.parties(), conf);
        addName(out, disc, "notifyParty", "Notify party", b.notifyParty(), str(ex.get("notifyParty")),
                reg.parties(), conf);
        addName(out, disc, "vessel", "Navio", b.vessel(), str(ex.get("vessel")), reg.vessels(), conf);
        addText(out, "voyage", b.voyage(), str(ex.get("voyage")), conf);
        addName(out, disc, "portLoading", "Porto de embarque", b.portLoading(), str(ex.get("portLoading")),
                reg.ports(), conf);
        addName(out, disc, "portDischarge", "Porto de descarga", b.portDischarge(), str(ex.get("portDischarge")),
                reg.ports(), conf);
        addName(out, disc, "placeDelivery", "Local de entrega", b.placeDelivery(), str(ex.get("placeDelivery")),
                reg.ports(), conf);
        if (ex.get("containers") instanceof List<?> raw && !raw.isEmpty()) {
            List<String> read = new ArrayList<>();
            for (Object o : raw) {
                String n = BlValidator.normalizeContainer(o == null ? null : o.toString());
                if (!n.isEmpty()) {
                    read.add(n);
                }
            }
            List<String> current = b.containers() == null ? List.of() : b.containers().stream()
                    .map(BlValidator::normalizeContainer).toList();
            if (!read.isEmpty() && !read.equals(current)) {
                out.add(new OcrSuggestionView("containers", String.join(", ", current), String.join(", ", read),
                        conf));
            }
        }
        addText(out, "description", b.description(), str(ex.get("description")), conf);
        BigDecimal gross = num(ex.get("grossWeightKg"));
        if (gross != null && gross.signum() > 0
                && (b.grossWeight() == null || gross.compareTo(b.grossWeight()) != 0)) {
            out.add(new OcrSuggestionView("grossWeight", plain(b.grossWeight()), gross.toPlainString(), conf));
        }
        BigDecimal meas = num(ex.get("measurementM3"));
        if (meas != null && meas.signum() >= 0
                && (b.measurement() == null || meas.compareTo(b.measurement()) != 0)) {
            out.add(new OcrSuggestionView("measurement", plain(b.measurement()), meas.toPlainString(), conf));
        }
        String terms = str(ex.get("freightTerms"));
        if (terms != null && isOneOf(terms.toUpperCase(Locale.ROOT), "PREPAID", "COLLECT")) {
            addText(out, "freightTerms", b.freightTerms(), terms.toUpperCase(Locale.ROOT), conf);
        }
        addDate(out, disc, "issueDate", "Data de emissão", b.issueDate(), str(ex.get("issueDate")), conf);
        addDate(out, disc, "shippedOnBoard", "Embarque a bordo", b.shippedOnBoard(), str(ex.get("shippedOnBoard")),
                conf);
        addText(out, "observations", b.observations(), str(ex.get("observations")), conf);
        return out;
    }

    private static void addText(List<OcrSuggestionView> out, String campo, String atual, String sugerido,
            int conf) {
        if (sugerido == null || norm(atual).equals(norm(sugerido))) {
            return;
        }
        out.add(new OcrSuggestionView(campo, atual, sugerido.trim(), conf));
    }

    private static void addName(List<OcrSuggestionView> out, List<String> disc, String campo, String label,
            String atual, String lido, List<String> cadastro, int conf) {
        if (lido == null) {
            return;
        }
        Optional<String> canonical = match(lido, cadastro);
        if (canonical.isEmpty()) {
            disc.add(label + " \"" + lido + "\" não encontrado no cadastro; informe manualmente.");
            return;
        }
        addText(out, campo, atual, canonical.get(), conf);
    }

    private static void addDate(List<OcrSuggestionView> out, List<String> disc, String campo, String label,
            LocalDate atual, String lido, int conf) {
        if (lido == null) {
            return;
        }
        try {
            LocalDate d = LocalDate.parse(lido.trim());
            if (!d.equals(atual)) {
                out.add(new OcrSuggestionView(campo, atual == null ? null : atual.toString(), d.toString(), conf));
            }
        } catch (DateTimeParseException e) {
            disc.add(label + " \"" + lido + "\" ilegível ou fora do formato ISO.");
        }
    }

    /** Nome canonico do cadastro cujo nome normalizado (sem acento, caixa, pontuacao) e igual ao lido. */
    static Optional<String> match(String lido, List<String> cadastro) {
        String n = key(lido);
        if (n.isEmpty()) {
            return Optional.empty();
        }
        return cadastro.stream().filter(c -> c != null && key(c).equals(n)).findFirst();
    }

    static String key(String s) {
        if (s == null) {
            return "";
        }
        String t = Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
        t = t.toLowerCase(Locale.ROOT).replaceAll("\\([^)]*\\)", " ").replaceAll("[^a-z0-9]+", " ").trim();
        return t;
    }

    // ------------------------------------------------------------ aplicar sugestoes

    public BillOfLadingView applySuggestions(UUID org, UUID userId, UUID id, List<String> campos) {
        if (campos == null || campos.isEmpty()) {
            throw DueException.invalid("Informe ao menos um campo em \"campos\".");
        }
        port.inTenant(org, () -> {
            BillOfLading b = requireEditable(org, id);
            Document doc = latestFile(org, id).orElseThrow(() -> DueException.unprocessable("BL_NO_SUGGESTIONS",
                    "Não há sugestões de OCR pendentes para este BL."));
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
                throw DueException.unprocessable("BL_NO_SUGGESTIONS", "Nenhuma sugestão pendente para os campos informados.");
            }
            List<Named> customers = port.registry(org, RegistryKind.CUSTOMER);
            List<Named> vessels = port.registry(org, RegistryKind.VESSEL);
            Header h = header(b, chosen, name -> idOf(customers, name), name -> idOf(vessels, name));
            boolean ok;
            try {
                ok = port.update(org, id, h, b.version());
            } catch (DuplicateKeyException e) {
                throw new DueException("BL_DUPLICATE", "Já existe um BL com o número " + h.number() + ".", 409);
            }
            if (!ok) {
                throw DueException.conflict("O BL foi alterado por outro usuário. Recarregue e tente novamente.");
            }
            bls.recompute(org, id);
            ((ObjectNode) root.path("ocr")).set("sugestoes", DueAiSupport.MAPPER.valueToTree(remaining));
            port.updateOcrSummary(org, doc.id(), root.toString());
            port.addEvent(org, id, userId, "Sugestões do OCR aplicadas", String.join(", ", chosen.keySet()), "OCR");
            return null;
        });
        return bls.get(org, id);
    }

    private static UUID idOf(List<Named> list, String name) {
        return list.stream().filter(n -> n.id() != null && key(n.name()).equals(key(name))).map(Named::id)
                .findFirst().orElse(null);
    }

    /** Aplica os campos escolhidos sobre o BL; ids de consignee/notify/navio sao resolvidos pelo nome canonico. */
    static Header header(BillOfLading b, Map<String, String> v, Function<String, UUID> customerId,
            Function<String, UUID> vesselId) {
        UUID consigneeId = b.consigneeId();
        String consignee = pickText(v, "consignee", b.consignee());
        if (v.containsKey("consignee")) {
            consigneeId = customerId.apply(consignee);
        }
        UUID notifyId = b.notifyPartyId();
        String notify = pickText(v, "notifyParty", b.notifyParty());
        if (v.containsKey("notifyParty")) {
            notifyId = customerId.apply(notify);
        }
        UUID vId = b.vesselId();
        String vessel = pickText(v, "vessel", b.vessel());
        if (v.containsKey("vessel")) {
            vId = vesselId.apply(vessel);
        }
        BlType type = v.containsKey("type") ? BlType.parse(v.get("type")) : b.type();
        List<String> containers = b.containers();
        if (v.containsKey("containers") && v.get("containers") != null) {
            containers = new ArrayList<>();
            for (String s : v.get("containers").split("[,;]")) {
                String n = BlValidator.normalizeContainer(s);
                if (!n.isEmpty()) {
                    containers.add(n);
                }
            }
        }
        String terms = v.containsKey("freightTerms") && v.get("freightTerms") != null
                ? v.get("freightTerms").trim().toUpperCase(Locale.ROOT) : b.freightTerms();
        return new Header(pickText(v, "blNumber", b.number()), type, pickText(v, "shipper", b.shipper()), consigneeId,
                consignee, notifyId, notify, vId, vessel, pickText(v, "voyage", b.voyage()), b.carrierId(),
                pickText(v, "portLoading", b.portLoading()), pickText(v, "portDischarge", b.portDischarge()),
                pickText(v, "placeDelivery", b.placeDelivery()), containers,
                pickText(v, "description", b.description()), pickNum(v, "grossWeight", b.grossWeight()),
                pickNum(v, "measurement", b.measurement()), terms, pickDate(v, "issueDate", b.issueDate()),
                pickDate(v, "shippedOnBoard", b.shippedOnBoard()), b.exportId(), b.invoiceId(), b.dueId(),
                b.embarqueId(), pickText(v, "observations", b.observations()));
    }

    private static String pickText(Map<String, String> v, String key, String current) {
        return v.containsKey(key) && v.get(key) != null && !v.get(key).isBlank() ? v.get(key).trim() : current;
    }

    private static BigDecimal pickNum(Map<String, String> v, String key, BigDecimal current) {
        if (!v.containsKey(key) || v.get(key) == null) {
            return current;
        }
        try {
            return new BigDecimal(v.get(key).trim()).setScale(3, RoundingMode.HALF_UP);
        } catch (NumberFormatException e) {
            throw DueException.invalid("Valor sugerido inválido: " + v.get(key));
        }
    }

    private static LocalDate pickDate(Map<String, String> v, String key, LocalDate current) {
        if (!v.containsKey(key) || v.get(key) == null) {
            return current;
        }
        try {
            return LocalDate.parse(v.get(key).trim());
        } catch (DateTimeParseException e) {
            throw DueException.invalid("Data sugerida inválida: " + v.get(key));
        }
    }

    // ------------------------------------------------------------ download

    public DownloadView download(UUID org, UUID id) {
        String key = port.inTenant(org, () -> {
            bls.require(org, id);
            return latestFile(org, id).map(Document::storageKey).orElseThrow(() -> new DueException(
                    "BL_FILE_NOT_FOUND", "Este BL ainda não tem arquivo anexado.", 404));
        });
        StoragePort.SignedUrl url = storage.signedDownload(key);
        return new DownloadView(url.url(), url.expiresAt());
    }

    // ------------------------------------------------------------ IA

    record Ctx(BillOfLading bl, Evaluation ev, String input, String hash) {
    }

    private Ctx context(UUID org, UUID id) {
        return port.inTenant(org, () -> {
            BillOfLading b = bls.require(org, id);
            Evaluation ev = bls.evaluation(org, b);
            String input = inputJson(b, ev);
            return new Ctx(b, ev, input, DueAiSupport.sha256(input));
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
                "BL_INSIGHT_NOT_FOUND", "Ainda não há insights de IA para este BL.", 404));
        return view(ctx, readPayload(s[0]), s[2], OffsetDateTime.parse(s[3]), true);
    }

    private static InsightView view(Ctx ctx, Payload p, String model, OffsetDateTime at, boolean cached) {
        List<AlertView> alerts = new ArrayList<>();
        for (Check k : ctx.ev().checks()) {
            if (!"pass".equals(k.status())) {
                alerts.add(new AlertView(k.severity(), k.message()));
            }
        }
        return new InsightView(ctx.ev().score(), alerts, p.suggestions() == null ? List.of() : p.suggestions(),
                p.executiveSummary(), model, at, cached);
    }

    static String inputJson(BillOfLading b, Evaluation ev) {
        Map<String, Object> in = new LinkedHashMap<>();
        Map<String, Object> h = new LinkedHashMap<>();
        h.put("numero", b.number());
        h.put("tipo", b.type().name());
        h.put("status", b.status().name());
        h.put("shipper", b.shipper());
        h.put("consignee", b.consignee());
        h.put("notifyParty", b.notifyParty());
        h.put("navio", b.vessel());
        h.put("viagem", b.voyage());
        h.put("portoEmbarque", b.portLoading());
        h.put("portoDescarga", b.portDischarge());
        h.put("localEntrega", b.placeDelivery());
        h.put("containers", b.containers());
        h.put("descricaoCarga", b.description());
        h.put("pesoBrutoKg", plain(b.grossWeight()));
        h.put("medicaoM3", plain(b.measurement()));
        h.put("termosFrete", b.freightTerms());
        h.put("emissao", b.issueDate() == null ? null : b.issueDate().toString());
        h.put("embarqueABordo", b.shippedOnBoard() == null ? null : b.shippedOnBoard().toString());
        h.put("invoiceVinculada", b.invoiceId() != null);
        h.put("exportacaoVinculada", b.exportId() != null);
        h.put("dueVinculada", b.dueId() != null);
        in.put("billOfLading", h);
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
                Você é um especialista em documentação de exportação marítima brasileira e em Bill of Lading \
                (conhecimento de embarque). Analise o BL abaixo, a conferência cruzada com invoice e packing list e \
                as validações determinísticas.
                Responda SOMENTE com um objeto JSON, sem texto fora dele e sem cercas de código, neste formato exato:
                {"bottlenecks":[string],"suggestions":[{"field":string,"suggestion":string,"reason":string,"source":string,"confidence":0-100,"impact":"HIGH|MEDIUM|LOW"}],"rejectionAdjustment":0,"executiveSummary":string}
                Regras:
                - Português do Brasil; no máximo 8 sugestões práticas (ex.: tipo do BL e liberação, consistência de \
                partes, navio e portos, containers, peso e medição, termos de frete, datas de emissão e embarque).
                - NUNCA invente números de documentos, datas, pesos, normas ou valores que não estejam na entrada.
                - "source" deve indicar a base (ex.: "validação determinística", "dados do BL").
                ENTRADA:
                """ + inputJson;
    }

    static Payload readPayload(String json) {
        try {
            return DueAiSupport.MAPPER.readValue(json, Payload.class);
        } catch (Exception e) {
            throw new DueException("BL_INSIGHT_CORRUPTED", "O insight salvo está ilegível. Gere novamente.", 500);
        }
    }

    // ------------------------------------------------------------ util

    private BillOfLading requireEditable(UUID org, UUID id) {
        BillOfLading b = bls.require(org, id);
        if (!b.status().editable()) {
            throw DueException.unprocessable("BL_NOT_EDITABLE",
                    "BL " + b.status().label().toLowerCase(Locale.ROOT) + " não pode ser editado.");
        }
        return b;
    }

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

    private static boolean isOneOf(String v, String... options) {
        for (String o : options) {
            if (o.equals(v)) {
                return true;
            }
        }
        return false;
    }

    private static String plain(BigDecimal v) {
        return v == null ? null : v.toPlainString();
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
        String n = name == null || name.isBlank() ? "bill-of-lading" : name.replaceAll("[\\\\/]", "_");
        n = n.replaceAll("[^A-Za-z0-9._-]", "_");
        return n.length() > 120 ? n.substring(n.length() - 120) : n;
    }

    private static String message(RuntimeException e) {
        return e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
    }
}
