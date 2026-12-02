package com.eip.modules.customs.application;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import com.eip.modules.customs.domain.model.DueException;
import com.eip.modules.customs.domain.model.ReModel.Header;
import com.eip.modules.customs.domain.model.ReModel.Item;
import com.fasterxml.jackson.databind.JsonNode;

/** Parsers puros de importacao de REs: CSV do ERP, JSON e mapeamento da extracao OCR (sem I/O externo). */
final class ReImportParser {

    static final int MAX_LINES = 500;
    static final String CSV_HEADER = "reNumber;originalDate;exporterName;exporterCnpj;clientName;destinationCountry;"
            + "incoterm;portOrigin;transportMode;operationNature;currency;productName;ncm;quantity;unit;value;"
            + "netWeightKg;grossWeightKg;lot";
    private static final List<String> COLUMNS = List.of(CSV_HEADER.split(";"));

    private ReImportParser() {
    }

    record RowError(int linha, String mensagem) {
    }

    /** RE lido do arquivo; {@code line} e a linha (CSV) ou posicao (JSON) do primeiro registro. */
    record ParsedRe(int line, Header header, List<Item> items) {
    }

    record Result(List<ParsedRe> res, List<RowError> errors) {
    }

    static String csvTemplate() {
        return "\uFEFF" + CSV_HEADER + "\r\n"
                + "RE250000001;2024-03-15;Exportadora Exemplo Ltda;11.222.333/0001-81;Cliente Exemplo GmbH;DE;FOB;"
                + "BRSSZ;MARITIMO;Venda;USD;Soja em grãos;12019000;100;TON;45000.00;100000;102000;LOTE-001\r\n";
    }

    // ------------------------------------------------------------------ CSV

    static Result parseCsv(byte[] bytes) {
        String text = new String(bytes, StandardCharsets.UTF_8);
        if (text.startsWith("\uFEFF")) {
            text = text.substring(1);
        }
        int nl = text.indexOf('\n');
        String first = nl < 0 ? text : text.substring(0, nl);
        char delim = count(first, ';') >= count(first, ',') ? ';' : ',';
        List<Row> rows = tokenize(text, delim);
        if (rows.isEmpty()) {
            throw DueException.unprocessable("RE_IMPORT_EMPTY", "O arquivo CSV está vazio.");
        }
        List<String> head = new ArrayList<>();
        for (String h : rows.get(0).cells()) {
            head.add(h.trim().toLowerCase(Locale.ROOT));
        }
        if (!head.contains("renumber")) {
            throw DueException.unprocessable("RE_IMPORT_HEADER",
                    "Cabeçalho inválido: a coluna reNumber é obrigatória. Baixe o modelo em /bff/re/importar/modelo.");
        }
        List<Row> data = rows.subList(1, rows.size());
        if (data.size() > MAX_LINES) {
            throw DueException.unprocessable("RE_IMPORT_LIMIT", "O arquivo excede o limite de " + MAX_LINES
                    + " linhas.");
        }
        Map<String, Builder> groups = new LinkedHashMap<>();
        Set<String> bad = new LinkedHashSet<>();
        List<RowError> errors = new ArrayList<>();
        for (Row r : data) {
            Map<String, String> m = new LinkedHashMap<>();
            for (int i = 0; i < head.size(); i++) {
                m.put(head.get(i), i < r.cells().size() ? r.cells().get(i).trim() : "");
            }
            String num = m.getOrDefault("renumber", "");
            if (num.isBlank()) {
                errors.add(new RowError(r.line(), "reNumber é obrigatório."));
                continue;
            }
            try {
                Builder b = groups.computeIfAbsent(num, k -> new Builder(r.line(), headerOf(num, m)));
                Item it = itemOf(m);
                if (it != null) {
                    b.items.add(it);
                }
            } catch (IllegalArgumentException e) {
                errors.add(new RowError(r.line(), e.getMessage()));
                bad.add(num);
            }
        }
        return finish(groups, bad, errors);
    }

    private record Row(int line, List<String> cells) {
    }

    private static List<Row> tokenize(String s, char delim) {
        List<Row> rows = new ArrayList<>();
        List<String> cells = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean quoted = false;
        int line = 1;
        int rowLine = 1;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (quoted) {
                if (c == '"') {
                    if (i + 1 < s.length() && s.charAt(i + 1) == '"') {
                        cur.append('"');
                        i++;
                    } else {
                        quoted = false;
                    }
                } else {
                    if (c == '\n') {
                        line++;
                    }
                    cur.append(c);
                }
            } else if (c == '"') {
                quoted = true;
            } else if (c == delim) {
                cells.add(cur.toString());
                cur.setLength(0);
            } else if (c == '\n' || c == '\r') {
                if (c == '\r' && i + 1 < s.length() && s.charAt(i + 1) == '\n') {
                    i++;
                }
                cells.add(cur.toString());
                cur.setLength(0);
                addRow(rows, cells, rowLine);
                cells = new ArrayList<>();
                line++;
                rowLine = line;
            } else {
                cur.append(c);
            }
        }
        if (cur.length() > 0 || !cells.isEmpty()) {
            cells.add(cur.toString());
            addRow(rows, cells, rowLine);
        }
        return rows;
    }

    private static void addRow(List<Row> rows, List<String> cells, int line) {
        if (cells.stream().allMatch(x -> x.isBlank())) {
            return;
        }
        rows.add(new Row(line, cells));
    }

    private static int count(String s, char c) {
        return (int) s.chars().filter(x -> x == c).count();
    }

    private static Header headerOf(String num, Map<String, String> m) {
        return new Header(num, n(m.get("exportername")), n(m.get("exportercnpj")), n(m.get("clientname")),
                n(m.get("destinationcountry")), upper(m.get("incoterm")), n(m.get("portorigin")),
                upper(m.get("transportmode")), n(m.get("operationnature")),
                m.get("currency") == null || m.get("currency").isBlank() ? "USD" : m.get("currency").toUpperCase(
                        Locale.ROOT),
                BigDecimal.ZERO, date(m.get("originaldate")));
    }

    private static Item itemOf(Map<String, String> m) {
        String name = n(m.get("productname"));
        String ncm = n(m.get("ncm"));
        BigDecimal q = dec(m.get("quantity"), "quantity");
        BigDecimal v = dec(m.get("value"), "value");
        BigDecimal net = dec(m.get("netweightkg"), "netWeightKg");
        BigDecimal gross = dec(m.get("grossweightkg"), "grossWeightKg");
        if (name == null && ncm == null && q == null && v == null && net == null && gross == null) {
            return null;
        }
        return new Item(null, name, ncm, q, upper(m.get("unit")), v, net, gross, n(m.get("lot")));
    }

    // ------------------------------------------------------------------ JSON

    static Result parseJson(byte[] bytes) {
        JsonNode root;
        try {
            root = DueAiSupport.MAPPER.readTree(bytes);
        } catch (IOException e) {
            throw DueException.unprocessable("RE_IMPORT_JSON", "JSON inválido: " + (e instanceof com.fasterxml.jackson.core.JsonProcessingException j ? j.getOriginalMessage() : e.getMessage()));
        }
        if (root != null && root.isObject()) {
            JsonNode arr = root.has("res") ? root.get("res") : root.get("registros");
            root = arr != null && arr.isArray() ? arr : DueAiSupport.MAPPER.createArrayNode().add(root);
        }
        if (root == null || !root.isArray()) {
            throw DueException.unprocessable("RE_IMPORT_JSON", "Esperado um array JSON de REs.");
        }
        if (root.size() > MAX_LINES) {
            throw DueException.unprocessable("RE_IMPORT_LIMIT", "O arquivo excede o limite de " + MAX_LINES
                    + " registros.");
        }
        Map<String, Builder> groups = new LinkedHashMap<>();
        Set<String> bad = new LinkedHashSet<>();
        List<RowError> errors = new ArrayList<>();
        int pos = 0;
        for (JsonNode n : root) {
            pos++;
            if (!n.isObject()) {
                errors.add(new RowError(pos, "Registro inválido: esperado um objeto."));
                continue;
            }
            String num = text(n, "reNumber");
            if (num == null) {
                errors.add(new RowError(pos, "reNumber é obrigatório."));
                continue;
            }
            try {
                Map<String, String> m = new LinkedHashMap<>();
                for (String c : COLUMNS) {
                    m.put(c.toLowerCase(Locale.ROOT), text(n, c) == null ? "" : text(n, c));
                }
                if (groups.containsKey(num)) {
                    errors.add(new RowError(pos, "RE " + num + " duplicado no arquivo."));
                    continue;
                }
                Builder b = new Builder(pos, headerOf(num, m));
                JsonNode its = n.get("itens");
                if (its != null && its.isArray()) {
                    for (JsonNode i : its) {
                        Map<String, String> im = new LinkedHashMap<>();
                        for (String c : COLUMNS) {
                            im.put(c.toLowerCase(Locale.ROOT), text(i, c) == null ? "" : text(i, c));
                        }
                        Item it = itemOf(im);
                        if (it != null) {
                            b.items.add(it);
                        }
                    }
                }
                groups.put(num, b);
            } catch (IllegalArgumentException e) {
                errors.add(new RowError(pos, e.getMessage()));
            }
        }
        return finish(groups, bad, errors);
    }

    // ------------------------------------------------------------------ OCR

    /** Converte a extracao do OCR (REGISTRO_EXPORTACAO, como Map) em RE; campos ausentes ficam nulos. */
    static ParsedRe fromOcr(Map<String, Object> ex) {
        Map<String, Object> e = ex == null ? Map.of() : ex;
        List<Item> items = new ArrayList<>();
        if (e.get("lines") instanceof List<?> lines) {
            for (Object o : lines) {
                if (o instanceof Map<?, ?> l) {
                    items.add(new Item(null, DueOcrSupport.str(l.get("productName")), DueOcrSupport.str(l.get("ncm")),
                            DueOcrSupport.num(l.get("quantity")), upper(DueOcrSupport.str(l.get("unit"))),
                            DueOcrSupport.num(l.get("value")), DueOcrSupport.num(l.get("netWeightKg")),
                            DueOcrSupport.num(l.get("grossWeightKg")), DueOcrSupport.str(l.get("lot"))));
                }
            }
        }
        BigDecimal total = DueOcrSupport.num(e.get("totalValue"));
        if (total == null) {
            total = items.stream().map(i -> i.value() == null ? BigDecimal.ZERO : i.value()).reduce(BigDecimal.ZERO,
                    BigDecimal::add);
        }
        String cur = upper(DueOcrSupport.str(e.get("currency")));
        LocalDate date = null;
        try {
            date = date(DueOcrSupport.str(e.get("originalDate")));
        } catch (IllegalArgumentException ignored) {
            // data ilegivel no documento: mantem nulo
        }
        Header h = new Header(DueOcrSupport.str(e.get("reNumber")), DueOcrSupport.str(e.get("exporterName")),
                DueOcrSupport.str(e.get("exporterCnpj")), DueOcrSupport.str(e.get("clientName")),
                DueOcrSupport.str(e.get("destinationCountry")), upper(DueOcrSupport.str(e.get("incoterm"))),
                DueOcrSupport.str(e.get("portOrigin")), upper(DueOcrSupport.str(e.get("transportMode"))),
                DueOcrSupport.str(e.get("operationNature")), cur == null ? "USD" : cur, total, date);
        return new ParsedRe(1, h, items);
    }

    // ------------------------------------------------------------------ util

    private static final class Builder {
        final int line;
        final Header header;
        final List<Item> items = new ArrayList<>();

        Builder(int line, Header header) {
            this.line = line;
            this.header = header;
        }
    }

    private static Result finish(Map<String, Builder> groups, Set<String> bad, List<RowError> errors) {
        List<ParsedRe> out = new ArrayList<>();
        for (Map.Entry<String, Builder> e : groups.entrySet()) {
            if (bad.contains(e.getKey())) {
                continue;
            }
            Builder b = e.getValue();
            BigDecimal total = b.items.stream().map(i -> i.value() == null ? BigDecimal.ZERO : i.value())
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            Header h = b.header;
            out.add(new ParsedRe(b.line, new Header(h.reNumber(), h.exporterName(), h.exporterCnpj(), h.clientName(),
                    h.destinationCountry(), h.incoterm(), h.portOrigin(), h.transportMode(), h.operationNature(),
                    h.currency(), total, h.originalDate()), b.items));
        }
        errors.sort(java.util.Comparator.comparingInt(RowError::linha));
        return new Result(out, errors);
    }

    private static String text(JsonNode n, String f) {
        JsonNode v = n == null ? null : n.get(f);
        return v == null || v.isNull() || !v.isValueNode() ? null : v.asText().trim();
    }

    private static String n(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static String upper(String s) {
        return s == null || s.isBlank() ? null : s.trim().toUpperCase(Locale.ROOT);
    }

    /** Aceita 1234.56, 1.234,56 e 1234,56. Vazio vira nulo; invalido ou negativo lanca IllegalArgumentException. */
    static BigDecimal dec(String s, String field) {
        if (s == null || s.isBlank()) {
            return null;
        }
        String t = s.trim().replace(" ", "");
        int c = t.lastIndexOf(',');
        int d = t.lastIndexOf('.');
        if (c >= 0 && d >= 0) {
            t = c > d ? t.replace(".", "").replace(',', '.') : t.replace(",", "");
        } else if (c >= 0) {
            t = t.replace(',', '.');
        } else if (d >= 0 && t.indexOf('.') != d) {
            t = t.replace(".", "");
        }
        try {
            BigDecimal v = new BigDecimal(t);
            if (v.signum() < 0) {
                throw new IllegalArgumentException("O campo " + field + " não pode ser negativo.");
            }
            return v;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Valor numérico inválido em " + field + ": " + s + ".");
        }
    }

    static LocalDate date(String s) {
        if (s == null || s.isBlank()) {
            return null;
        }
        String t = s.trim();
        try {
            if (t.matches("\\d{4}-\\d{2}-\\d{2}.*")) {
                return LocalDate.parse(t.substring(0, 10));
            }
            return LocalDate.parse(t, DateTimeFormatter.ofPattern("dd/MM/yyyy"));
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("Data inválida em originalDate: " + s + " (use yyyy-MM-dd ou dd/MM/yyyy).");
        }
    }
}
