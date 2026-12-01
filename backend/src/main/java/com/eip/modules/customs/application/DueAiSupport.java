package com.eip.modules.customs.application;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import com.eip.modules.customs.domain.model.DueException;
import com.eip.modules.customs.domain.model.DueModel.Attribute;
import com.eip.modules.customs.domain.model.DueModel.Document;
import com.eip.modules.customs.domain.model.DueModel.Due;
import com.eip.modules.customs.domain.model.DueModel.Evaluation;
import com.eip.modules.customs.domain.model.DueModel.Item;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/** Entrada, prompts, hash, parse/validacao das respostas da IA e merge de atributos (sem I/O). */
final class DueAiSupport {

    static final ObjectMapper MAPPER = new ObjectMapper()
            .configure(com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
    static final int MAX_LIST = 8;
    static final int MAX_ATTRIBUTES = 50;
    private static final Set<String> IMPACTS = Set.of("HIGH", "MEDIUM", "LOW");

    private DueAiSupport() {
    }

    record Suggestion(String field, String suggestion, String reason, String source, int confidence,
            String impact) {
    }

    record Parsed(List<String> bottlenecks, List<Suggestion> suggestions, int adjustment, String executiveSummary) {
    }

    // ------------------------------------------------------------ entrada e hash

    /** Entrada compacta e deterministica (nao inclui versao, datas de atualizacao nem a probabilidade ajustada). */
    static String inputJson(Due due, List<Item> items, List<Attribute> attrs, List<Document> docs, Evaluation ev) {
        Map<String, Object> in = new LinkedHashMap<>();
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("status", due.status().name());
        d.put("exportador", due.exporterName());
        d.put("cnpjExportador", due.exporterCnpj());
        d.put("importador", due.importerName());
        d.put("paisDestino", due.destinationCountry());
        d.put("portoOrigem", due.portOrigin());
        d.put("portoDestino", due.portDestination());
        d.put("incoterm", due.incoterm());
        d.put("modal", due.transportMode());
        d.put("contrato", due.contractNumber());
        d.put("invoice", due.invoiceNumber());
        d.put("moeda", due.currency());
        d.put("valorTotal", due.totalValue() == null ? null : due.totalValue().toPlainString());
        in.put("due", d);
        List<Object> its = new ArrayList<>();
        for (Item i : items) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("produto", i.productName());
            m.put("ncm", i.ncm());
            m.put("quantidade", plain(i.quantity()));
            m.put("unidade", i.unit());
            m.put("preco", plain(i.unitPrice()));
            m.put("total", plain(i.totalValue()));
            m.put("pesoLiquidoKg", plain(i.netWeightKg()));
            m.put("pesoBrutoKg", plain(i.grossWeightKg()));
            its.add(m);
        }
        in.put("itens", its);
        List<Object> ats = new ArrayList<>();
        for (Attribute a : attrs) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("ncm", a.ncm());
            m.put("nome", a.name());
            m.put("valor", a.value());
            m.put("obrigatorio", a.required());
            ats.add(m);
        }
        in.put("atributos", ats);
        List<Object> ds = new ArrayList<>();
        for (Document x : docs) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("tipo", x.docType());
            m.put("numero", x.docNumber());
            m.put("emissao", x.issueDate() == null ? null : x.issueDate().toString());
            m.put("status", x.status());
            ds.add(m);
        }
        in.put("documentos", ds);
        List<Object> vs = new ArrayList<>();
        ev.validations().forEach(v -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("verificacao", v.checkName());
            m.put("resultado", v.status());
            m.put("severidade", v.severity());
            m.put("mensagem", v.message());
            vs.add(m);
        });
        in.put("validacoes", vs);
        in.put("scoreDeterministico", ev.score());
        try {
            return MAPPER.writeValueAsString(in);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    static String sha256(String s) {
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

    static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    static int rejection(int score, int adjustment) {
        return clamp(100 - score + clamp(adjustment, -15, 15), 0, 100);
    }

    // ------------------------------------------------------------ prompts

    static String insightPrompt(String inputJson) {
        return """
                Você é um analista de conformidade aduaneira de exportação brasileira. Analise a DU-E abaixo (JSON de entrada) \
                e as validações determinísticas já calculadas.
                Responda SOMENTE com um objeto JSON, sem texto fora dele e sem cercas de código, neste formato exato:
                {"bottlenecks":[string],"suggestions":[{"field":string,"suggestion":string,"reason":string,"source":string,"confidence":0-100,"impact":"HIGH|MEDIUM|LOW"}],"rejectionAdjustment":inteiro entre -15 e 15,"executiveSummary":string}
                Regras:
                - Escreva em português do Brasil, no máximo 8 gargalos e 8 sugestões.
                - NUNCA invente números de documentos, datas, normas, certificados, NCMs ou valores que não estejam na entrada. \
                Se algo não puder ser afirmado com a entrada, não afirme.
                - "source" deve indicar a base da sugestão (ex.: "validação determinística", "dados da DU-E").
                - "rejectionAdjustment" é positivo se os riscos aumentam a chance de rejeição além do score e negativo se diminuem.
                ENTRADA:
                """ + inputJson;
    }

    static String attributesPrompt(List<Item> items) {
        List<Map<String, Object>> list = new ArrayList<>();
        for (Item i : items) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("ncm", i.ncm());
            m.put("produto", i.productName());
            list.add(m);
        }
        String json;
        try {
            json = MAPPER.writeValueAsString(list);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
        return """
                Você é especialista em classificação fiscal (NCM) e atributos de produtos do Portal Único Siscomex. \
                Para cada NCM de 8 dígitos dos itens abaixo, liste os atributos relevantes para a DU-E.
                Responda SOMENTE com um array JSON, sem texto fora dele e sem cercas de código, neste formato exato:
                [{"ncm":"8 dígitos","name":string,"value":string,"required":true|false,"confidence":0-100}]
                Regras: português do Brasil; use apenas NCMs presentes na entrada; deixe "value" vazio quando o valor \
                não puder ser deduzido do nome do produto; NUNCA invente códigos, números de certificado ou valores.
                ITENS:
                """ + json;
    }

    // ------------------------------------------------------------ parse

    /** Remove cercas ```json e isola o primeiro objeto/array JSON. */
    static String strip(String raw, char open, char close) {
        if (raw == null) {
            return "";
        }
        String s = raw.trim().replaceAll("(?s)^```[a-zA-Z]*\\s*", "").replaceAll("(?s)\\s*```\\s*$", "").trim();
        int a = s.indexOf(open);
        int b = s.lastIndexOf(close);
        return a >= 0 && b > a ? s.substring(a, b + 1) : s;
    }

    static Parsed parseInsight(String raw) {
        JsonNode root;
        try {
            root = MAPPER.readTree(strip(raw, '{', '}'));
        } catch (Exception e) {
            throw invalid("A IA não devolveu um JSON válido.");
        }
        if (root == null || !root.isObject()) {
            throw invalid("A IA não devolveu um objeto JSON.");
        }
        List<String> bottlenecks = new ArrayList<>();
        for (JsonNode n : array(root, "bottlenecks")) {
            String t = text(n);
            if (t != null && bottlenecks.size() < MAX_LIST) {
                bottlenecks.add(cut(t, 300));
            }
        }
        List<Suggestion> suggestions = new ArrayList<>();
        for (JsonNode n : array(root, "suggestions")) {
            if (!n.isObject() || suggestions.size() >= MAX_LIST) {
                continue;
            }
            String field = text(n.get("field"));
            String sug = text(n.get("suggestion"));
            if (field == null || sug == null) {
                continue;
            }
            String reason = text(n.get("reason"));
            String source = text(n.get("source"));
            JsonNode c = n.get("confidence");
            int conf = c != null && c.isNumber() ? clamp(c.asInt(), 0, 100) : 0;
            String impact = text(n.get("impact"));
            impact = impact == null ? "MEDIUM" : impact.toUpperCase(Locale.ROOT);
            if (!IMPACTS.contains(impact)) {
                impact = "MEDIUM";
            }
            suggestions.add(new Suggestion(cut(field, 120), cut(sug, 400), reason == null ? "" : cut(reason, 400),
                    source == null ? "IA" : cut(source, 120), conf, impact));
        }
        JsonNode adj = root.get("rejectionAdjustment");
        int adjustment = adj != null && adj.isNumber() ? clamp(adj.asInt(), -15, 15) : 0;
        String summary = text(root.get("executiveSummary"));
        if (bottlenecks.isEmpty() && suggestions.isEmpty() && summary == null) {
            throw invalid("A resposta da IA não contém campos esperados.");
        }
        return new Parsed(bottlenecks, suggestions, adjustment, summary == null ? "" : cut(summary, 1500));
    }

    /** Atributos sugeridos: so NCMs validos (presentes nos itens), nome obrigatorio, confianca 0..100. */
    static List<Attribute> parseAttributes(String raw, Set<String> validNcms) {
        JsonNode root;
        try {
            String s = strip(raw, '[', ']');
            root = MAPPER.readTree(s);
            if (root != null && root.isObject()) {
                root = MAPPER.readTree(strip(raw, '{', '}'));
                for (JsonNode f : root) {
                    if (f.isArray()) {
                        root = f;
                        break;
                    }
                }
            }
        } catch (Exception e) {
            throw invalid("A IA não devolveu um JSON válido de atributos.");
        }
        if (root == null || !root.isArray()) {
            throw invalid("A IA não devolveu uma lista de atributos.");
        }
        List<Attribute> out = new ArrayList<>();
        for (JsonNode n : root) {
            if (!n.isObject() || out.size() >= MAX_ATTRIBUTES) {
                continue;
            }
            String ncm = text(n.get("ncm"));
            ncm = ncm == null ? null : ncm.replaceAll("\\D", "");
            String name = text(n.get("name"));
            if (ncm == null || !validNcms.contains(ncm) || name == null) {
                continue;
            }
            String value = text(n.get("value"));
            JsonNode req = n.get("required");
            JsonNode c = n.get("confidence");
            int conf = c != null && c.isNumber() ? clamp(c.asInt(), 0, 100) : 0;
            out.add(new Attribute(null, ncm, cut(name, 200), value == null ? "" : cut(value, 500),
                    req != null && req.asBoolean(false), true, conf, "IA"));
        }
        return out;
    }

    /** Mescla sem sobrescrever atributos do usuario com valor preenchido. */
    static List<Attribute> mergeAttributes(List<Attribute> existing, List<Attribute> suggested) {
        List<Attribute> result = new ArrayList<>(existing);
        for (Attribute s : suggested) {
            int idx = -1;
            for (int i = 0; i < result.size(); i++) {
                Attribute e = result.get(i);
                if (eq(e.ncm(), s.ncm()) && e.name() != null && e.name().equalsIgnoreCase(s.name())) {
                    idx = i;
                    break;
                }
            }
            if (idx < 0) {
                result.add(s);
                continue;
            }
            Attribute e = result.get(idx);
            boolean userFilled = "USUARIO".equals(e.source()) && e.value() != null && !e.value().isBlank();
            if (userFilled) {
                continue;
            }
            boolean keepValue = s.value() == null || s.value().isBlank();
            result.set(idx, new Attribute(e.id(), e.ncm(), e.name(), keepValue ? e.value() : s.value(),
                    e.required() || s.required(), true, s.aiConfidence(), "IA"));
        }
        return result;
    }

    /** Ajuste de rejeicao gravado no payload do insight (0 se ausente/ilegivel). */
    static int adjustmentOf(String payloadJson) {
        try {
            JsonNode n = MAPPER.readTree(payloadJson).get("rejectionAdjustment");
            return n != null && n.isNumber() ? clamp(n.asInt(), -15, 15) : 0;
        } catch (Exception e) {
            return 0;
        }
    }

    // ------------------------------------------------------------ util

    private static boolean eq(String a, String b) {
        return (a == null ? "" : a).equals(b == null ? "" : b);
    }

    private static Iterable<JsonNode> array(JsonNode root, String field) {
        JsonNode n = root.get(field);
        return n != null && n.isArray() ? n : List.<JsonNode>of();
    }

    private static String text(JsonNode n) {
        if (n == null || n.isNull() || !n.isValueNode()) {
            return null;
        }
        String t = n.asText().trim();
        return t.isEmpty() ? null : t;
    }

    private static String cut(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max);
    }

    private static String plain(java.math.BigDecimal n) {
        return n == null ? null : n.stripTrailingZeros().toPlainString();
    }

    private static DueException invalid(String msg) {
        return new DueException("AI_INVALID_RESPONSE", msg + " Tente novamente.", 502);
    }
}
