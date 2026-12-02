package com.eip.modules.customs.domain.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.eip.modules.customs.domain.model.PackModel.Check;
import com.eip.modules.customs.domain.model.PackModel.Evaluation;
import com.eip.modules.customs.domain.model.PackModel.Header;
import com.eip.modules.customs.domain.model.PackModel.InvoiceFacts;
import com.eip.modules.customs.domain.model.PackModel.InvoiceLine;
import com.eip.modules.customs.domain.model.PackModel.Item;
import com.eip.modules.customs.domain.model.PackModel.PackingList;
import com.eip.modules.customs.domain.model.PackModel.Totals;

/**
 * Totais, discrepancia de peso, validacoes e completude da Packing List (docs/packing-list-contract.md, secoes
 * 2 e 3). Pesos: CRITICAL 4, HIGH 3, MEDIUM 2, LOW 1; somente "pass" conta como aprovado.
 */
public final class PackValidator {

    private static final Pattern DIM = Pattern.compile(
            "^\\s*(\\d+(?:[.,]\\d+)?)\\s*[xX*]\\s*(\\d+(?:[.,]\\d+)?)\\s*[xX*]\\s*(\\d+(?:[.,]\\d+)?)\\s*(?:cm)?\\s*$");
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private PackValidator() {
    }

    /** Volume em m3 de {@code count} volumes com dimensoes "CxLxA" em cm; 0 quando nao interpretavel. */
    public static BigDecimal volume(String dimensions, int count) {
        if (dimensions == null || count <= 0) {
            return BigDecimal.ZERO;
        }
        Matcher m = DIM.matcher(dimensions);
        if (!m.matches()) {
            return BigDecimal.ZERO;
        }
        BigDecimal v = num(m.group(1)).multiply(num(m.group(2))).multiply(num(m.group(3)))
                .divide(BigDecimal.valueOf(1_000_000), 6, RoundingMode.HALF_UP).multiply(BigDecimal.valueOf(count));
        return v.setScale(3, RoundingMode.HALF_UP);
    }

    private static BigDecimal num(String s) {
        return new BigDecimal(s.replace(',', '.'));
    }

    public static Totals totals(List<Item> items) {
        int packages = 0;
        BigDecimal gross = BigDecimal.ZERO;
        BigDecimal net = BigDecimal.ZERO;
        BigDecimal vol = BigDecimal.ZERO;
        for (Item i : items) {
            packages += i.packageCount();
            gross = gross.add(nz(i.grossWeightKg()));
            net = net.add(nz(i.netWeightKg()));
            vol = vol.add(nz(i.volumeM3()));
        }
        return new Totals(packages, gross, net, vol);
    }

    /** |total - invoice| / invoice x 100 com 2 casas; 0 quando a invoice nao tem peso para comparar. */
    public static BigDecimal discrepancy(BigDecimal total, BigDecimal invoice) {
        if (invoice == null || invoice.signum() <= 0) {
            return BigDecimal.ZERO.setScale(2);
        }
        return nz(total).subtract(invoice).abs().multiply(HUNDRED).divide(invoice, 2, RoundingMode.HALF_UP);
    }

    /** Completude: % dos campos obrigatorios preenchidos (10 campos). */
    public static int completeness(PackingList pl, List<Item> items) {
        int total = 10;
        int ok = 0;
        ok += pl.invoiceId() != null ? 1 : 0;
        ok += has(pl.exporterName()) ? 1 : 0;
        ok += has(pl.exporterCnpj()) ? 1 : 0;
        ok += has(pl.buyerName()) ? 1 : 0;
        ok += has(pl.buyerCountry()) ? 1 : 0;
        ok += has(pl.portOrigin()) ? 1 : 0;
        ok += has(pl.portDestination()) ? 1 : 0;
        ok += pl.issueDate() != null ? 1 : 0;
        ok += !items.isEmpty() ? 1 : 0;
        ok += !items.isEmpty() && items.stream().allMatch(PackValidator::itemComplete) ? 1 : 0;
        return Math.round(100f * ok / total);
    }

    private static boolean itemComplete(Item i) {
        return validNcm(i.ncm()) && has(i.packageType()) && i.packageCount() > 0 && nz(i.grossWeightKg()).signum() > 0
                && nz(i.netWeightKg()).signum() > 0 && nz(i.quantity()).signum() > 0;
    }

    public static Evaluation evaluate(PackingList pl, List<Item> items, InvoiceFacts invoice) {
        List<Check> c = new ArrayList<>();
        c.add(invoice != null ? pass("Invoice vinculada", "Invoice " + invoice.number() + " vinculada.", "CRITICAL")
                : fail("Invoice vinculada", "Nenhuma invoice existente vinculada.", "CRITICAL",
                        "Vincule a packing list a uma invoice."));
        c.add(items.isEmpty()
                ? fail("Itens", "A packing list não possui itens.", "CRITICAL", "Adicione ao menos um item.")
                : pass("Itens", items.size() + " item(ns) informado(s).", "CRITICAL"));
        c.add(all(items, i -> validNcm(i.ncm()), "NCM", "Todos os itens possuem NCM de 8 dígitos.",
                "Há itens sem NCM de 8 dígitos.", "HIGH", "Informe o NCM com 8 dígitos."));
        c.add(all(items, i -> nz(i.netWeightKg()).signum() > 0 && nz(i.netWeightKg()).compareTo(nz(i.grossWeightKg())) <= 0,
                "Pesos por item", "Peso líquido positivo e menor ou igual ao bruto em todos os itens.",
                "Há itens com peso líquido zerado ou maior que o bruto.", "HIGH",
                "Revise os pesos líquido e bruto."));
        c.add(all(items, i -> nz(i.quantity()).signum() > 0, "Quantidade", "Quantidade positiva em todos os itens.",
                "Há itens com quantidade zerada.", "HIGH", "Informe a quantidade dos itens."));
        c.add(all(items, i -> has(i.packageType()) && i.packageCount() > 0, "Volumes",
                "Tipo e quantidade de volumes informados.", "Há itens sem tipo ou quantidade de volumes.", "MEDIUM",
                "Informe o tipo de embalagem e o número de volumes."));
        BigDecimal totalGross = totals(items).grossWeight();
        BigDecimal totalNet = totals(items).netWeight();
        if (invoice == null) {
            c.add(warn("Peso bruto x invoice", "Sem invoice para comparar o peso bruto.", "MEDIUM", null));
            c.add(warn("Peso líquido x invoice", "Sem invoice para comparar o peso líquido.", "MEDIUM", null));
            c.add(warn("Itens x invoice", "Sem invoice para comparar os itens.", "MEDIUM", null));
        } else {
            c.add(weight("Peso bruto x invoice", discrepancy(totalGross, invoice.grossWeight())));
            c.add(weight("Peso líquido x invoice", discrepancy(totalNet, invoice.netWeight())));
            c.add(coherent(items, invoice.lines()));
        }
        c.add(has(pl.buyerName()) && has(pl.portOrigin()) && has(pl.portDestination())
                ? pass("Comprador e portos", "Comprador e portos informados.", "MEDIUM")
                : fail("Comprador e portos", "Comprador ou portos ausentes.", "MEDIUM",
                        "Informe comprador, porto de origem e de destino."));
        c.add(all(items, i -> has(i.marks()) && has(i.dimensions()), "Marcas e dimensões",
                "Marcas e dimensões preenchidas.", "Há itens sem marcas ou dimensões.", "LOW",
                "Preencha marcas e dimensões."));
        boolean needsEmbarque = pl.status().ordinal() >= PackStatus.APROVADO.ordinal();
        c.add(!needsEmbarque || pl.embarqueId() != null
                ? pass("Embarque", needsEmbarque ? "Embarque vinculado." : "Vínculo ainda não exigido.", "LOW")
                : fail("Embarque", "Packing list aprovada sem embarque vinculado.", "LOW",
                        "Vincule a packing list a um embarque."));

        int sum = 0;
        int ok = 0;
        boolean critical = false;
        for (Check k : c) {
            int w = weight(k.severity());
            sum += w;
            if ("pass".equals(k.status())) {
                ok += w;
            } else if ("fail".equals(k.status()) && "CRITICAL".equals(k.severity())) {
                critical = true;
            }
        }
        return new Evaluation(c, sum == 0 ? 0 : Math.round(100f * ok / sum), critical);
    }

    private static Check weight(String name, BigDecimal pct) {
        String msg = "Divergência de " + pct.toPlainString() + "% em relação à invoice.";
        if (pct.compareTo(BigDecimal.ONE) <= 0) {
            return pass(name, msg, "MEDIUM");
        }
        if (pct.compareTo(BigDecimal.valueOf(3)) <= 0) {
            return warn(name, msg, "MEDIUM", "Confira os pesos informados.");
        }
        return fail(name, msg, "HIGH", "Corrija os pesos: a divergência excede 3%.");
    }

    private static Check coherent(List<Item> items, List<InvoiceLine> lines) {
        List<String> a = new ArrayList<>();
        for (Item i : items) {
            a.add(digits(i.ncm()) + "|" + nz(i.quantity()).stripTrailingZeros().toPlainString());
        }
        List<String> b = new ArrayList<>();
        for (InvoiceLine l : lines) {
            b.add(digits(l.ncm()) + "|" + nz(l.quantity()).stripTrailingZeros().toPlainString());
        }
        a.sort(null);
        b.sort(null);
        return a.equals(b) ? pass("Itens x invoice", "Itens coerentes com a invoice.", "MEDIUM")
                : warn("Itens x invoice", "NCM ou quantidades divergem dos itens da invoice.", "MEDIUM",
                        "Compare os itens com a invoice.");
    }

    private static Check all(List<Item> items, java.util.function.Predicate<Item> p, String name, String okMsg,
            String badMsg, String sev, String suggestion) {
        return !items.isEmpty() && items.stream().allMatch(p) ? pass(name, okMsg, sev)
                : fail(name, items.isEmpty() ? "Sem itens para verificar." : badMsg, sev, suggestion);
    }

    public static int weight(String severity) {
        return switch (severity) {
            case "CRITICAL" -> 4;
            case "HIGH" -> 3;
            case "MEDIUM" -> 2;
            default -> 1;
        };
    }

    public static boolean validNcm(String ncm) {
        return ncm != null && ncm.matches("\\d{8}");
    }

    private static String digits(String s) {
        return s == null ? "" : s.replaceAll("\\D", "");
    }

    private static Check pass(String n, String m, String s) {
        return new Check(n, "pass", m, s, null);
    }

    private static Check warn(String n, String m, String s, String sug) {
        return new Check(n, "warning", m, s, sug);
    }

    private static Check fail(String n, String m, String s, String sug) {
        return new Check(n, "fail", m, s, sug);
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    private static boolean has(String s) {
        return s != null && !s.isBlank();
    }

    /** Cabecalho vazio para criacao sem dados. */
    public static Header emptyHeader() {
        return new Header(null, null, null, null, null, null, null, null, null, null, null);
    }
}
