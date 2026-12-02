package com.eip.modules.customs.application;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;

import com.eip.modules.ai.domain.port.in.AnalyzeUseCase;
import com.eip.modules.ai.domain.port.in.AnalyzeUseCase.AnalysisView;
import com.eip.modules.ai.domain.port.in.AnalyzeUseCase.AnalyzeCommand;
import com.eip.modules.ai.domain.port.in.OcrExtractionUseCase;
import com.eip.modules.ai.domain.port.in.OcrExtractionUseCase.OcrCommand;
import com.eip.modules.ai.domain.port.in.OcrExtractionUseCase.OcrExtractionView;
import com.eip.modules.customs.application.CertViews.CertRelatedDocView;
import com.eip.modules.customs.application.CertViews.CertView;
import com.eip.modules.customs.application.CertViews.CountryRequirementView;
import com.eip.modules.customs.domain.model.CertModel.Cert;
import com.eip.modules.customs.domain.model.CertModel.Check;
import com.eip.modules.customs.domain.model.CertModel.Document;
import com.eip.modules.customs.domain.model.CertModel.Evaluation;
import com.eip.modules.customs.domain.model.CertModel.Header;
import com.eip.modules.customs.domain.model.CertStatus;
import com.eip.modules.customs.domain.model.CertTipo;
import com.eip.modules.customs.domain.model.CertValidator;
import com.eip.modules.customs.domain.model.DueException;
import com.eip.modules.customs.domain.port.out.CertPort;
import com.eip.modules.document.api.StoragePort;
import com.fasterxml.jackson.databind.JsonNode;

import lombok.RequiredArgsConstructor;
/**
 * Certificados parte 2: arquivo do certificado no storage (GCS) com OCR e revisao de sugestoes, download por
 * URL assinada e insights de IA com cache por hash. Chamadas externas ficam fora das transacoes.
 */
@Service
@RequiredArgsConstructor
public class CertEnrichmentService {

    static final int MAX_BYTES = 15 * 1024 * 1024;
    static final String OCR_KIND = "CERTIFICADO_EXPORTACAO";

    public record OcrSuggestionView(String campo, String valorAtual, String valorSugerido, int confianca) {
    }

    public record OcrView(int score, boolean needsReview, List<String> discrepancies, List<OcrSuggestionView> sugestoes) {
    }

    public record UploadView(CertRelatedDocView documento, OcrView ocr) {
    }

    public record DownloadView(String url, OffsetDateTime expiresAt) {
    }

    public record AlertView(String severity, String message, OffsetDateTime detectedAt) {
    }

    public record SuggestionView(String action, String reason, String norm, int confidence, String impact) {
    }

    public record InsightView(int complianceScore, String rejectionRisk, List<AlertView> alerts,
            List<SuggestionView> suggestions, List<CountryRequirementView> countryRequirements, String executiveSummary,
            String model, OffsetDateTime generatedAt, boolean cached) {
    }

    record Payload(List<SuggestionView> suggestions, String executiveSummary) {
    }

    private final CertPort port;
    private final CertService certs;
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
        Cert cert = port.inTenant(org, () -> editable(org, id));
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
            List<OcrSuggestionView> sug = suggest(cert, ex, r.completenessScore(), disc);
            view = new OcrView(r.completenessScore(), r.needsReview(), disc, sug);
            summary.put("provider", r.provider());
            summary.put("model", r.model());
        } catch (RuntimeException e) {
            view = new OcrView(0, true, List.of("Falha ao ler o certificado por OCR: " + message(e)
                    + " O arquivo foi salvo; revise os dados manualmente."), List.of());
        }
        summary.put("ocr", view);
        final OcrView ocrView = view;
        String json = json(summary);
        UUID docId = port.inTenant(org, () -> {
            Document d = port.addFile(org, id, key, mime, bytes.length, safe, json);
            port.addEvent(org, id, userId, "Arquivo do certificado anexado", safe, "EIP");
            port.addEvent(org, id, userId, "OCR do certificado", "Score " + ocrView.score() + ", "
                    + ocrView.sugestoes().size() + " sugestão(ões).", "OCR");
            return d.id();
        });
        certs.validate(org, userId, id);
        CertRelatedDocView doc = certs.documents(org, id).stream().filter(d -> d.id().equals(docId.toString()))
                .findFirst().orElseThrow();
        return new UploadView(doc, ocrView);
    }
    /** Sugestoes so para campos aplicaveis; produto/importador divergentes viram discrepancia (exigem cadastro). */
    static List<OcrSuggestionView> suggest(Cert c, Map<String, Object> ex, int score, List<String> disc) {
        List<OcrSuggestionView> out = new ArrayList<>();
        add(out, "certificateNumber", c.certificateNumber(), str(ex.get("certificateNumber")), score);
        String tipo = upper(str(ex.get("certificateType")));
        if (tipo != null) {
            try {
                add(out, "tipo", c.tipo().name(), CertTipo.parse(tipo).name(), score);
            } catch (RuntimeException ignored) {
                disc.add("Tipo de certificado lido (" + tipo + ") não reconhecido.");
            }
        }
        add(out, "issuingAuthority", c.issuingAuthority(), str(ex.get("issuingAuthority")), score);
        add(out, "issueDate", c.issueDate() == null ? null : c.issueDate().toString(), isoDate(ex.get("issueDate")), score);
        add(out, "expiryDate", c.expiryDate() == null ? null : c.expiryDate().toString(), isoDate(ex.get("expiryDate")),
                score);
        String country = upper(str(ex.get("destinationCountry")));
        if (country != null && country.matches("[A-Z]{2}")) {
            add(out, "destinationCountry", c.destinationCountry(), country, score);
        }
        add(out, "lotNumber", c.lotNumber(), str(ex.get("lotNumber")), score);
        differs(disc, "Produto", c.productName(), str(ex.get("productName")));
        differs(disc, "Importador", c.importerName(), str(ex.get("importerName")));
        String ncm = str(ex.get("ncm"));
        if (ncm != null && c.ncm() != null && !ncm.replaceAll("\\D", "").equals(c.ncm().replaceAll("\\D", ""))) {
            disc.add("NCM do documento (" + ncm + ") difere do NCM do produto cadastrado (" + c.ncm() + ").");
        }
        return out;
    }

    private static void add(List<OcrSuggestionView> out, String campo, String atual, String sugerido, int score) {
        if (sugerido == null || sugerido.isBlank() || Objects.equals(norm(atual), norm(sugerido))) {
            return;
        }
        out.add(new OcrSuggestionView(campo, atual, sugerido.trim(), Math.max(0, Math.min(100, score))));
    }

    private static void differs(List<String> disc, String label, String atual, String lido) {
        if (lido != null && atual != null && !norm(atual).equals(norm(lido))) {
            disc.add(label + " no documento (\"" + lido + "\") difere do cadastrado (\"" + atual
                    + "\"). Ajuste pelo cadastro, se necessário.");
        }
    }

    public CertView applySuggestions(UUID org, UUID userId, UUID id, List<String> campos) {
        if (campos == null || campos.isEmpty()) {
            throw DueException.invalid("Informe ao menos um campo em \"campos\".");
        }
        port.inTenant(org, () -> {
            Cert c = editable(org, id);
            Document doc = latestFile(org, id).orElseThrow(() -> DueException.unprocessable("CERT_NO_SUGGESTIONS",
                    "Não há sugestões de OCR pendentes para este certificado."));
            JsonNode root = parse(doc.ocrSummaryJson());
            JsonNode sug = root.path("ocr").path("sugestoes");
            Map<String, String> chosen = new LinkedHashMap<>();
            List<JsonNode> remaining = new ArrayList<>();
            for (JsonNode s : sug) {
                String campo = s.path("campo").asText();
                if (campos.contains(campo)) {
                    chosen.put(campo, s.path("valorSugerido").asText(null));
                } else {
                    remaining.add(s);
                }
            }
            if (chosen.isEmpty()) {
                throw DueException.unprocessable("CERT_NO_SUGGESTIONS",
                        "Nenhuma sugestão pendente para os campos informados.");
            }
            Header h = apply(c, chosen);
            boolean ok;
            try {
                ok = port.update(org, id, h, c.version());
            } catch (org.springframework.dao.DuplicateKeyException e) {
                throw new DueException("CERT_DUPLICATE", "Já existe um certificado com o número " + h.certificateNumber()
                        + ". Não aplique a sugestão de número ou ajuste o certificado existente.", 409);
            }
            if (!ok) {
                throw DueException.conflict("O certificado foi alterado por outro usuário. Recarregue e tente novamente.");
            }
            ((com.fasterxml.jackson.databind.node.ObjectNode) root.path("ocr"))
                    .set("sugestoes", DueAiSupport.MAPPER.valueToTree(remaining));
            port.updateOcrSummary(org, doc.id(), root.toString());
            port.addEvent(org, id, userId, "Sugestões do OCR aplicadas", String.join(", ", chosen.keySet()), "OCR");
            return null;
        });
        certs.validate(org, userId, id);
        return certs.get(org, id);
    }

    static Header apply(Cert c, Map<String, String> v) {
        CertTipo tipo = v.containsKey("tipo") ? CertTipo.parse(v.get("tipo")) : c.tipo();
        LocalDate issue = v.containsKey("issueDate") ? date(v.get("issueDate")) : c.issueDate();
        LocalDate expiry = v.containsKey("expiryDate") ? date(v.get("expiryDate")) : c.expiryDate();
        return new Header(tipo, v.getOrDefault("certificateNumber", c.certificateNumber()), c.productId(),
                c.productName(), c.ncm(), v.getOrDefault("destinationCountry", c.destinationCountry()),
                c.exporterName(), c.importerId(), c.importerName(),
                v.getOrDefault("issuingAuthority", c.issuingAuthority()), issue, expiry, c.exportId(), c.dueId(),
                v.getOrDefault("lotNumber", c.lotNumber()), c.notes());
    }

    public DownloadView download(UUID org, UUID id) {
        String key = port.inTenant(org, () -> {
            port.find(org, id).orElseThrow(() -> new DueException("CERT_NOT_FOUND", "Certificado não encontrado.", 404));
            return latestFile(org, id).map(Document::storageKey).orElseThrow(() -> new DueException(
                    "CERT_FILE_NOT_FOUND", "Este certificado ainda não tem arquivo anexado.", 404));
        });
        StoragePort.SignedUrl url = storage.signedDownload(key);
        return new DownloadView(url.url(), url.expiresAt());
    }
    // ------------------------------------------------------------ IA

    public InsightView generateInsight(UUID org, UUID userId, UUID id) {
        Ctx ctx = context(org, id);
        Optional<String[]> saved = port.inTenant(org, () -> port.insight(org, id));
        if (saved.isPresent() && ctx.hash().equals(saved.get()[1])) {
            return view(ctx, readPayload(saved.get()[0]), saved.get()[2], OffsetDateTime.parse(saved.get()[3]), true);
        }
        AnalysisView r = ai.analyze(new AnalyzeCommand("RISK_ANALYSIS", prompt(ctx.input())));
        Payload p = parse(r.output(), true);
        String model = r.model();
        return port.inTenant(org, () -> {
            port.saveInsight(org, id, json(p), ctx.hash(), model);
            port.addEvent(org, id, userId, "Insights de IA gerados", p.suggestions().size() + " recomendação(ões).", "IA");
            String[] s = port.insight(org, id).orElseThrow();
            return view(ctx, p, s[2], OffsetDateTime.parse(s[3]), false);
        });
    }

    public InsightView latestInsight(UUID org, UUID id) {
        Ctx ctx = context(org, id);
        String[] s = port.inTenant(org, () -> port.insight(org, id)).orElseThrow(() -> new DueException(
                "CERT_INSIGHT_NOT_FOUND", "Ainda não há insights de IA para este certificado.", 404));
        return view(ctx, readPayload(s[0]), s[2], OffsetDateTime.parse(s[3]), true);
    }

    record Ctx(Evaluation ev, List<CountryRequirementView> reqs, String input, String hash) {
    }

    private Ctx context(UUID org, UUID id) {
        List<CountryRequirementView> reqs = certs.applicableRequirements(org, id);
        return port.inTenant(org, () -> {
            Cert c = port.find(org, id).orElseThrow(() -> new DueException("CERT_NOT_FOUND",
                    "Certificado não encontrado.", 404));
            LocalDate today = CertService.today();
            Evaluation ev = CertValidator.evaluate(c, port.reference(org, c, today), today);
            String input = inputJson(c, c.effectiveStatus(today), ev, reqs);
            return new Ctx(ev, reqs, input, DueAiSupport.sha256(input));
        });
    }

    static String inputJson(Cert c, CertStatus status, Evaluation ev, List<CountryRequirementView> reqs) {
        Map<String, Object> in = new LinkedHashMap<>();
        Map<String, Object> h = new LinkedHashMap<>();
        h.put("numero", c.certificateNumber());
        h.put("tipo", c.tipo().name());
        h.put("status", status.name());
        h.put("produto", c.productName());
        h.put("ncm", c.ncm());
        h.put("paisDestino", c.destinationCountry());
        h.put("exportador", c.exporterName());
        h.put("importador", c.importerName());
        h.put("orgaoEmissor", c.issuingAuthority());
        h.put("emissao", c.issueDate() == null ? null : c.issueDate().toString());
        h.put("validade", c.expiryDate() == null ? null : c.expiryDate().toString());
        h.put("vinculadoExportacao", c.exportId() != null);
        h.put("vinculadoDue", c.dueId() != null);
        in.put("certificado", h);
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
        List<Map<String, Object>> rq = new ArrayList<>();
        for (CountryRequirementView r : reqs) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("tipo", r.certificateType());
            m.put("nivel", r.level());
            m.put("atendida", r.atendida());
            m.put("fonte", r.source());
            rq.add(m);
        }
        in.put("exigenciasAplicaveis", rq);
        in.put("score", ev.score());
        in.put("risco", ev.risk());
        return json(in);
    }

    static String prompt(String inputJson) {
        return """
                Você é um especialista em certificação de exportação brasileira (MAPA, câmaras de comércio, \
                certificadoras). Analise o certificado abaixo, as validações determinísticas e as exigências aplicáveis.
                Responda SOMENTE com um objeto JSON, sem texto fora dele e sem cercas de código, neste formato exato:
                {"suggestions":[{"action":string,"reason":string,"norm":string,"confidence":0-100,"impact":"HIGH|MEDIUM|LOW"}],"executiveSummary":string}
                Regras:
                - Português do Brasil; no máximo 6 recomendações práticas.
                - "norm" SOMENTE pode citar uma fonte que esteja na entrada (campo "fonte" das exigências); caso \
                contrário deixe "norm" vazio. NUNCA invente normas, artigos, números, datas ou certificados.
                - Não repita o score nem invente percentuais; o resumo deve usar apenas fatos da entrada.
                ENTRADA:
                """ + inputJson;
    }
    private static InsightView view(Ctx ctx, Payload p, String model, OffsetDateTime at, boolean cached) {
        List<AlertView> alerts = new ArrayList<>();
        for (Check k : ctx.ev().checks()) {
            if (!"pass".equals(k.status())) {
                alerts.add(new AlertView(k.severity(), k.message(), at));
            }
        }
        return new InsightView(ctx.ev().score(), ctx.ev().risk(), alerts, p.suggestions(), ctx.reqs(),
                p.executiveSummary(), model, at, cached);
    }

    static Payload parse(String raw, boolean strict) {
        JsonNode root;
        try {
            root = DueAiSupport.MAPPER.readTree(DueAiSupport.strip(raw, '{', '}'));
        } catch (Exception e) {
            throw new DueException("AI_INVALID_RESPONSE", "A IA não devolveu um JSON válido. Tente novamente.", 502);
        }
        if (root == null || !root.isObject()) {
            throw new DueException("AI_INVALID_RESPONSE", "A IA não devolveu um objeto JSON. Tente novamente.", 502);
        }
        List<SuggestionView> list = new ArrayList<>();
        for (JsonNode n : root.path("suggestions")) {
            String action = text(n.get("action"));
            if (action == null || list.size() >= 6) {
                continue;
            }
            JsonNode c = n.get("confidence");
            int conf = c != null && c.isNumber() ? Math.max(0, Math.min(100, c.asInt())) : 0;
            String impact = upper(text(n.get("impact")));
            if (impact == null || !List.of("HIGH", "MEDIUM", "LOW").contains(impact)) {
                impact = "MEDIUM";
            }
            String norm = text(n.get("norm"));
            list.add(new SuggestionView(cut(action, 300), cut(nvl(text(n.get("reason"))), 400),
                    norm == null ? "" : cut(norm, 160), conf, impact));
        }
        String summary = text(root.get("executiveSummary"));
        if (strict && list.isEmpty() && summary == null) {
            throw new DueException("AI_INVALID_RESPONSE", "A resposta da IA não contém os campos esperados.", 502);
        }
        return new Payload(list, summary == null ? "" : cut(summary, 1500));
    }

    static Payload readPayload(String json) {
        try {
            return DueAiSupport.MAPPER.readValue(json, Payload.class);
        } catch (Exception e) {
            throw new DueException("CERT_INSIGHT_CORRUPTED", "O insight salvo está ilegível. Gere novamente.", 500);
        }
    }

    // ------------------------------------------------------------ util

    private Cert editable(UUID org, UUID id) {
        Cert c = port.find(org, id).orElseThrow(() -> new DueException("CERT_NOT_FOUND", "Certificado não encontrado.",
                404));
        if (c.status() == CertStatus.ARQUIVADO) {
            throw DueException.unprocessable("CERT_ARCHIVED", "Certificado arquivado não pode ser alterado.");
        }
        return c;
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

    private static String isoDate(Object o) {
        String s = str(o);
        if (s == null) {
            return null;
        }
        try {
            return LocalDate.parse(s.length() > 10 ? s.substring(0, 10) : s).toString();
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static LocalDate date(String s) {
        try {
            return s == null ? null : LocalDate.parse(s);
        } catch (RuntimeException e) {
            throw DueException.invalid("Data sugerida inválida: " + s);
        }
    }

    private static String str(Object o) {
        if (o == null) {
            return null;
        }
        String s = o.toString().trim();
        return s.isEmpty() || "null".equalsIgnoreCase(s) ? null : s;
    }

    private static String text(JsonNode n) {
        return n == null || n.isNull() || n.asText().isBlank() ? null : n.asText().trim();
    }

    private static String upper(String s) {
        return s == null ? null : s.trim().toUpperCase(Locale.ROOT);
    }

    private static String norm(String s) {
        return s == null ? "" : s.trim().toLowerCase(Locale.ROOT);
    }

    private static String nvl(String s) {
        return s == null ? "" : s;
    }

    private static String cut(String s, int max) {
        return s.length() > max ? s.substring(0, max) : s;
    }

    private static String safeName(String name) {
        String n = name == null || name.isBlank() ? "certificado" : name.replaceAll("[\\\\/]", "_");
        n = n.replaceAll("[^A-Za-z0-9._-]", "_");
        return n.length() > 120 ? n.substring(n.length() - 120) : n;
    }

    private static String message(RuntimeException e) {
        return e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
    }
}