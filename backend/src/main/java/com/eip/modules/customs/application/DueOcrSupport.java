package com.eip.modules.customs.application;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.eip.modules.customs.domain.model.DueException;
import com.eip.modules.customs.domain.model.DueModel.Due;
import com.eip.modules.customs.domain.model.DueModel.Header;
import com.eip.modules.customs.domain.model.DueModel.Item;

/**
 * Converte a extracao do OCR (invoice/packing list) em sugestoes para a DU-E e aplica as aceitas. Os campos
 * seguem os nomes de {@code DueView}: importerName, destinationCountry, incoterm, invoiceNumber, currency,
 * totalValue e itens. O OCR atual nao extrai importador/pais, mas se vierem na extracao sao sugeridos.
 */
final class DueOcrSupport {

    static final String ITEMS = "itens";

    private DueOcrSupport() {
    }

    /** {@code valorSugerido} e texto (campos escalares) ou lista de itens (campo {@code itens}). */
    record Sugestao(String campo, String valorAtual, Object valorSugerido, int confianca) {
    }

    static List<Sugestao> suggest(Due due, List<Item> items, String docType, Map<String, Object> ex, int score) {
        List<Sugestao> out = new ArrayList<>();
        if (ex == null) {
            return out;
        }
        if ("COMMERCIAL_INVOICE".equals(docType)) {
            scalar(out, "importerName", due.importerName(), str(ex.get("importerName")), score);
            scalar(out, "destinationCountry", due.destinationCountry(), str(ex.get("destinationCountry")), score);
            scalar(out, "incoterm", due.incoterm(), upper(str(ex.get("incoterm"))), score);
            scalar(out, "invoiceNumber", due.invoiceNumber(), str(ex.get("invoiceNumber")), score);
            scalar(out, "currency", due.currency(), upper(str(ex.get("currency"))), score);
            BigDecimal total = num(ex.get("totalAmount"));
            if (total != null && (due.totalValue() == null || due.totalValue().compareTo(total) != 0)) {
                out.add(new Sugestao("totalValue", due.totalValue() == null ? "" : due.totalValue().toPlainString(),
                        total.toPlainString(), score));
            }
        }
        List<Map<String, Object>> lines = lines(ex.get("lines"));
        if (!lines.isEmpty()) {
            List<Map<String, Object>> proposed = "PACKING_LIST".equals(docType)
                    ? fromPackingLines(items, lines) : fromInvoiceLines(items, lines);
            if (!sameItems(items, proposed)) {
                out.add(new Sugestao(ITEMS, items.size() + " item(ns)", proposed, score));
            }
        }
        return out;
    }

    // ------------------------------------------------------------ itens

    private static List<Map<String, Object>> fromInvoiceLines(List<Item> existing, List<Map<String, Object>> lines) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> l : lines) {
            String sku = str(l.get("sku"));
            if (sku == null) {
                continue;
            }
            Item match = find(existing, sku);
            out.add(itemMap(sku, match == null ? null : match.ncm(), num(l.get("quantity")),
                    match == null ? null : match.unit(), num(l.get("unitPrice")),
                    match == null ? null : match.netWeightKg(), match == null ? null : match.grossWeightKg()));
        }
        return out;
    }

    private static List<Map<String, Object>> fromPackingLines(List<Item> existing, List<Map<String, Object>> lines) {
        List<Map<String, Object>> out = new ArrayList<>();
        List<String> used = new ArrayList<>();
        for (Map<String, Object> l : lines) {
            String sku = str(l.get("sku"));
            if (sku == null) {
                continue;
            }
            Item m = find(existing, sku);
            used.add(sku.toLowerCase(Locale.ROOT));
            out.add(itemMap(sku, m == null ? null : m.ncm(), m != null ? m.quantity() : num(l.get("quantity")),
                    m == null ? null : m.unit(), m == null ? null : m.unitPrice(), num(l.get("netWeightKg")),
                    num(l.get("grossWeightKg"))));
        }
        for (Item i : existing) {
            if (i.productName() != null && !used.contains(i.productName().toLowerCase(Locale.ROOT))) {
                out.add(itemMap(i.productName(), i.ncm(), i.quantity(), i.unit(), i.unitPrice(), i.netWeightKg(),
                        i.grossWeightKg()));
            }
        }
        return out;
    }

    private static Map<String, Object> itemMap(String name, String ncm, BigDecimal qty, String unit, BigDecimal price,
            BigDecimal net, BigDecimal gross) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("produto", name);
        m.put("ncm", ncm == null ? "" : ncm);
        m.put("quantidade", qty == null ? BigDecimal.ZERO : qty);
        m.put("unidade", unit == null ? "" : unit);
        m.put("preco", price == null ? BigDecimal.ZERO : price);
        m.put("pesoLiquidoKg", net == null ? BigDecimal.ZERO : net);
        m.put("pesoBrutoKg", gross == null ? BigDecimal.ZERO : gross);
        return m;
    }

    private static boolean sameItems(List<Item> items, List<Map<String, Object>> proposed) {
        if (items.size() != proposed.size()) {
            return false;
        }
        for (int i = 0; i < items.size(); i++) {
            Item a = items.get(i);
            Map<String, Object> b = proposed.get(i);
            if (!eqText(a.productName(), str(b.get("produto"))) || !eqNum(a.quantity(), num(b.get("quantidade")))
                    || !eqNum(a.unitPrice(), num(b.get("preco"))) || !eqNum(a.netWeightKg(), num(b.get("pesoLiquidoKg")))
                    || !eqNum(a.grossWeightKg(), num(b.get("pesoBrutoKg")))) {
                return false;
            }
        }
        return true;
    }

    private static Item find(List<Item> items, String name) {
        return items.stream().filter(i -> i.productName() != null && i.productName().equalsIgnoreCase(name))
                .findFirst().orElse(null);
    }

    /** Converte o valor sugerido do campo {@code itens} (lista de mapas) em itens da DU-E. */
    @SuppressWarnings("unchecked")
    static List<Item> toItems(Object value) {
        if (!(value instanceof List<?> list)) {
            throw DueException.invalid("Sugestão de itens inválida.");
        }
        List<Item> out = new ArrayList<>();
        for (Object o : list) {
            if (!(o instanceof Map<?, ?> raw)) {
                continue;
            }
            Map<String, Object> m = (Map<String, Object>) raw;
            BigDecimal q = nz(num(m.get("quantidade")));
            BigDecimal p = nz(num(m.get("preco")));
            String ncm = str(m.get("ncm"));
            out.add(new Item(null, str(m.get("produto")), ncm == null ? null : ncm.replaceAll("\\D", ""), q,
                    str(m.get("unidade")), p, q.multiply(p).setScale(2, java.math.RoundingMode.HALF_UP),
                    nz(num(m.get("pesoLiquidoKg"))), nz(num(m.get("pesoBrutoKg"))), List.of()));
        }
        return out;
    }

    /** Aplica um campo escalar aceito ao cabecalho. */
    static Header applyScalar(Header h, String campo, Object value) {
        String v = value == null ? null : value.toString().trim();
        if (v == null || v.isEmpty()) {
            throw DueException.invalid("Sugestão sem valor para o campo " + campo + ".");
        }
        return switch (campo) {
            case "importerName" -> new Header(h.exporterName(), h.exporterCnpj(), v, h.destinationCountry(),
                    h.portOrigin(), h.portDestination(), h.incoterm(), h.transportMode(), h.contractNumber(),
                    h.invoiceNumber(), h.currency(), h.totalValue());
            case "destinationCountry" -> new Header(h.exporterName(), h.exporterCnpj(), h.importerName(), v,
                    h.portOrigin(), h.portDestination(), h.incoterm(), h.transportMode(), h.contractNumber(),
                    h.invoiceNumber(), h.currency(), h.totalValue());
            case "incoterm" -> new Header(h.exporterName(), h.exporterCnpj(), h.importerName(),
                    h.destinationCountry(), h.portOrigin(), h.portDestination(), v.toUpperCase(Locale.ROOT),
                    h.transportMode(), h.contractNumber(), h.invoiceNumber(), h.currency(), h.totalValue());
            case "invoiceNumber" -> new Header(h.exporterName(), h.exporterCnpj(), h.importerName(),
                    h.destinationCountry(), h.portOrigin(), h.portDestination(), h.incoterm(), h.transportMode(),
                    h.contractNumber(), v, h.currency(), h.totalValue());
            case "currency" -> {
                String c = v.toUpperCase(Locale.ROOT);
                if (!c.matches("[A-Z]{3}")) {
                    throw DueException.invalid("Moeda sugerida inválida: " + v + ".");
                }
                yield new Header(h.exporterName(), h.exporterCnpj(), h.importerName(), h.destinationCountry(),
                        h.portOrigin(), h.portDestination(), h.incoterm(), h.transportMode(), h.contractNumber(),
                        h.invoiceNumber(), c, h.totalValue());
            }
            case "totalValue" -> {
                BigDecimal t = num(v);
                if (t == null || t.signum() < 0) {
                    throw DueException.invalid("Valor total sugerido inválido: " + v + ".");
                }
                yield new Header(h.exporterName(), h.exporterCnpj(), h.importerName(), h.destinationCountry(),
                        h.portOrigin(), h.portDestination(), h.incoterm(), h.transportMode(), h.contractNumber(),
                        h.invoiceNumber(), h.currency(), t);
            }
            default -> throw DueException.invalid("Campo de sugestão desconhecido: " + campo + ".");
        };
    }

    // ------------------------------------------------------------ util

    private static void scalar(List<Sugestao> out, String campo, String atual, String sugerido, int score) {
        if (sugerido != null && !sugerido.equalsIgnoreCase(atual == null ? "" : atual.trim())) {
            out.add(new Sugestao(campo, atual == null ? "" : atual, sugerido, score));
        }
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> lines(Object o) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (o instanceof List<?> l) {
            for (Object x : l) {
                if (x instanceof Map<?, ?> m) {
                    out.add((Map<String, Object>) m);
                }
            }
        }
        return out;
    }

    static String str(Object o) {
        if (o == null) {
            return null;
        }
        String s = o.toString().trim();
        return s.isEmpty() ? null : s;
    }

    static BigDecimal num(Object o) {
        if (o == null) {
            return null;
        }
        try {
            return new BigDecimal(o.toString().trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String upper(String s) {
        return s == null ? null : s.toUpperCase(Locale.ROOT);
    }

    private static boolean eqText(String a, String b) {
        return (a == null ? "" : a).equalsIgnoreCase(b == null ? "" : b);
    }

    private static boolean eqNum(BigDecimal a, BigDecimal b) {
        return nz(a).compareTo(nz(b)) == 0;
    }

    private static BigDecimal nz(BigDecimal n) {
        return n == null ? BigDecimal.ZERO : n;
    }
}
