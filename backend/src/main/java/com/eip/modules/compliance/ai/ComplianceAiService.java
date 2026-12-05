package com.eip.modules.compliance.ai;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.eip.modules.ai.domain.port.in.AnalyzeUseCase;
import com.eip.modules.ai.domain.port.in.AnalyzeUseCase.AnalysisView;
import com.eip.modules.ai.domain.port.in.AnalyzeUseCase.AnalyzeCommand;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;

/**
 * Wrapper de Servico_IA do modulo compliance (Req. 26.1, 26.3-26.7, 26.9, 26.10).
 * Recebe somente indicadores ja calculados, cacheia por hash SHA-256 da entrada (licenca_ai_insight, V76), instrui a IA a nao
 * inventar dados e filtra a resposta com {@link ComplianceAiGuard}. O uso e medido (ledger) por
 * {@link AnalyzeUseCase#analyze}; falhas da IA (indisponivel / franquia esgotada) propagam ao chamador, que deve
 * manter score, alertas e indicadores (Req. 26.8).
 */
@Service
public class ComplianceAiService {

    private static final Logger LOG = LoggerFactory.getLogger(ComplianceAiService.class);
    private static final String TASK = "RISK_ANALYSIS";
    private static final int MAX_SUGGESTIONS = 8;

    private static final ObjectMapper MAPPER = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false)
            .configure(MapperFeature.SORT_PROPERTIES_ALPHABETICALLY, true)
            .configure(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS, true);

    /** Resultado devolvido a tela. {@code discarded} = trechos descartados pela guarda. */
    public record Insight(String summary, List<String> suggestions, String model, OffsetDateTime generatedAt,
            boolean cached, int discarded) {
    }

    private record Payload(String summary, List<String> suggestions, int discarded) {
    }

    private final AnalyzeUseCase ai;
    private final ComplianceInsightStore store;

    public ComplianceAiService(AnalyzeUseCase ai, ComplianceInsightStore store) {
        this.ai = ai;
        this.store = store;
    }

    /**
     * Gera (ou le do cache) o insight de um licença a partir dos indicadores calculados.
     *
     * @param indicators indicadores ja calculados pelo Motor_Indicadores (valores simples, listas ou mapas)
     */
    public Insight generate(UUID org, ComplianceInsightKind kind, UUID subjectId, Map<String, Object> indicators) {
        String input = json(indicators);
        String hash = sha256(kind.name() + "|" + input);
        var saved = store.find(org, kind, subjectId);
        if (saved.isPresent() && hash.equals(saved.get().inputHash())) {
            return view(read(saved.get().payload()), saved.get().model(), saved.get().generatedAt(), true);
        }
        AnalysisView r = ai.analyze(new AnalyzeCommand(TASK, prompt(kind, input)));
        Payload p = guard(org, kind, subjectId, parse(r.output()), input);
        var s = store.save(org, kind, subjectId, json(p), hash, r.model());
        return view(p, s.model(), s.generatedAt(), false);
    }

    /**
     * Explicacao pontual sobre indicadores ja calculados, sem cache: para resultados que nao pertencem a um
     * registro persistido (ex.: pre-visualizacao). A chamada e medida na franquia e a resposta passa pela guarda.
     */
    public Insight explain(UUID org, ComplianceInsightKind kind, Map<String, Object> indicators) {
        String input = json(indicators);
        AnalysisView r = ai.analyze(new AnalyzeCommand(TASK, prompt(kind, input)));
        Payload p = guard(org, kind, null, parse(r.output()), input);
        return new Insight(p.summary(), p.suggestions() == null ? List.of() : p.suggestions(), r.model(),
                OffsetDateTime.now(), false, p.discarded());
    }

    /** Ultimo insight salvo, sem chamar a IA (cached=true). */
    public java.util.Optional<Insight> latest(UUID org, ComplianceInsightKind kind, UUID subjectId) {
        return store.find(org, kind, subjectId)
                .map(s -> view(read(s.payload()), s.model(), s.generatedAt(), true));
    }

    // ------------------------------------------------------------ prompt / parse / guarda

    static String prompt(ComplianceInsightKind kind, String indicatorsJson) {
        return """
                Você é um analista de compliance regulatório de comércio exterior. Escreva um resumo executivo e sugestões \
                sobre o(a) %s descrito(a) pelos indicadores JÁ CALCULADOS abaixo. Você não calcula nada: apenas redige.
                Responda SOMENTE com um objeto JSON, sem texto fora dele e sem cercas de código, neste formato exato:
                {"summary":string,"suggestions":[string]}
                Regras:
                - Português do Brasil, no máximo %d sugestões, frases curtas.
                - NUNCA invente números, datas, códigos, normas, nomes de pessoas, empresas, navios ou portos. Use \
                somente valores que constam literalmente na entrada.
                - Cite normas somente se o texto da norma constar da entrada.
                - Se o dado necessário não estiver na entrada, responda exatamente "Sem informação" em vez de estimar.
                ENTRADA:
                """.formatted(kind.label(), MAX_SUGGESTIONS) + indicatorsJson;
    }

    private static Payload parse(String raw) {
        String s = raw == null ? "" : raw.trim().replaceAll("(?s)^```[a-zA-Z]*\\s*", "").replaceAll("(?s)\\s*```\\s*$", "")
                .trim();
        int a = s.indexOf('{');
        int b = s.lastIndexOf('}');
        try {
            JsonNode root = MAPPER.readTree(a >= 0 && b > a ? s.substring(a, b + 1) : s);
            List<String> sug = new ArrayList<>();
            JsonNode arr = root.get("suggestions");
            if (arr != null && arr.isArray()) {
                for (JsonNode n : arr) {
                    if (n.isValueNode() && !n.asText().isBlank() && sug.size() < MAX_SUGGESTIONS) {
                        sug.add(n.asText().trim());
                    }
                }
            }
            JsonNode sm = root.get("summary");
            return new Payload(sm != null && sm.isValueNode() ? sm.asText().trim() : "", sug, 0);
        } catch (Exception e) {
            return new Payload(s, List.of(), 0);
        }
    }

    private Payload guard(UUID org, ComplianceInsightKind kind, UUID subjectId, Payload raw, String input) {
        int discarded = 0;
        List<String> offending = new ArrayList<>();
        ComplianceAiGuard.Result sm = ComplianceAiGuard.sanitize(raw.summary(), input);
        discarded += sm.discardedSegments();
        offending.addAll(sm.offendingTokens());
        List<String> sug = new ArrayList<>();
        for (String t : raw.suggestions()) {
            ComplianceAiGuard.Result r = ComplianceAiGuard.sanitize(t, input);
            discarded += r.discardedSegments();
            offending.addAll(r.offendingTokens());
            if (!ComplianceAiGuard.NO_INFO.equals(r.text())) {
                sug.add(r.text());
            }
        }
        if (discarded > 0) {
            LOG.warn("AI_HALLUCINATION_DISCARDED kind={} org={} subject={} segments={} tokens={}", kind, org,
                    subjectId, discarded, offending);
        }
        return new Payload(sm.text(), sug, discarded);
    }

    // ------------------------------------------------------------ util

    private static Insight view(Payload p, String model, String generatedAt, boolean cached) {
        return new Insight(p.summary(), p.suggestions() == null ? List.of() : p.suggestions(), model,
                parseTs(generatedAt), cached, p.discarded());
    }

    private static OffsetDateTime parseTs(String ts) {
        String t = ts.replace(' ', 'T');
        // Postgres devolve offsets como +00 / -03; normaliza para +HH:MM.
        if (t.matches(".*[+-]\\d{2}$")) {
            t = t + ":00";
        }
        return OffsetDateTime.parse(t);
    }

    private static Payload read(String payload) {
        try {
            return MAPPER.readValue(payload, Payload.class);
        } catch (Exception e) {
            return new Payload(ComplianceAiGuard.NO_INFO, List.of(), 0);
        }
    }

    private static String json(Object o) {
        try {
            return MAPPER.writeValueAsString(o);
        } catch (Exception e) {
            throw new IllegalStateException("Falha ao serializar JSON", e);
        }
    }

    private static String sha256(String s) {
        try {
            byte[] h = MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : h) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
