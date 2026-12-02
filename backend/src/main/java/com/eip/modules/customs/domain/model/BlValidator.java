package com.eip.modules.customs.domain.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Pattern;

import com.eip.modules.customs.domain.model.BlModel.BillOfLading;
import com.eip.modules.customs.domain.model.BlModel.Check;
import com.eip.modules.customs.domain.model.BlModel.Evaluation;
import com.eip.modules.customs.domain.model.BlModel.InvoiceFacts;

/**
 * Validacoes e score do Bill of Lading (docs/bill-of-lading-contract.md, secao 3). Pesos: CRITICAL 4, HIGH 3,
 * MEDIUM 2, LOW 1; somente "pass" conta como aprovado.
 */
public final class BlValidator {

    private static final Pattern ISO_6346 = Pattern.compile("^[A-Z]{4}\\d{7}$");
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private BlValidator() {
    }

    // ------------------------------------------------------------ ISO 6346

    /** Maiusculas, sem espacos, hifens ou pontos. */
    public static String normalizeContainer(String raw) {
        return raw == null ? "" : raw.replaceAll("[\\s\\-.]", "").toUpperCase(Locale.ROOT);
    }

    /** Valor da letra no calculo do digito verificador (A=10, pulando multiplos de 11). */
    static int letterValue(char c) {
        int v = 10;
        for (char x = 'A'; x < c; x++) {
            v++;
            if (v % 11 == 0) {
                v++;
            }
        }
        return v;
    }

    /** Padrao (4 letras + 7 digitos) e digito verificador ISO 6346. */
    public static boolean isValidContainer(String raw) {
        String s = normalizeContainer(raw);
        if (!ISO_6346.matcher(s).matches()) {
            return false;
        }
        int sum = 0;
        for (int i = 0; i < 10; i++) {
            char c = s.charAt(i);
            int v = Character.isLetter(c) ? letterValue(c) : c - '0';
            sum += v * (1 << i);
        }
        int check = (sum % 11) % 10;
        return check == s.charAt(10) - '0';
    }

    /** Containers (normalizados) que aparecem mais de uma vez. */
    public static Set<String> duplicates(List<String> containers) {
        Set<String> seen = new HashSet<>();
        Set<String> dup = new HashSet<>();
        for (String c : containers) {
            if (!seen.add(normalizeContainer(c))) {
                dup.add(normalizeContainer(c));
            }
        }
        return dup;
    }

    // ------------------------------------------------------------ peso

    /** |bl - packing| / packing x 100 com 2 casas; 0 quando a packing list nao tem peso. */
    public static BigDecimal discrepancy(BigDecimal bl, BigDecimal packing) {
        if (packing == null || packing.signum() <= 0) {
            return BigDecimal.ZERO.setScale(2);
        }
        return nz(bl).subtract(packing).abs().multiply(HUNDRED).divide(packing, 2, RoundingMode.HALF_UP);
    }

    // ------------------------------------------------------------ emissao

    /** Campos que faltam para emitir (numero, shipper, consignee, navio, portos e data de emissao). */
    public static List<String> missingForIssue(BillOfLading b) {
        List<String> m = new ArrayList<>();
        if (!has(b.number())) {
            m.add("número");
        }
        if (!has(b.shipper())) {
            m.add("shipper");
        }
        if (!has(b.consignee())) {
            m.add("consignee");
        }
        if (!has(b.vessel())) {
            m.add("navio");
        }
        if (!has(b.portLoading())) {
            m.add("porto de embarque");
        }
        if (!has(b.portDischarge())) {
            m.add("porto de descarga");
        }
        if (b.issueDate() == null) {
            m.add("data de emissão");
        }
        return m;
    }

    // ------------------------------------------------------------ validacoes

    /**
     * @param invoice dados da invoice vinculada (ou nulo)
     * @param portExists indica se o porto existe na referencia/portos da organizacao
     */
    public static Evaluation evaluate(BillOfLading b, InvoiceFacts invoice, Predicate<String> portExists) {
        List<Check> c = new ArrayList<>();
        c.add(has(b.number()) ? pass("Número do BL", "Número " + b.number() + ".", "CRITICAL")
                : fail("Número do BL", "Número do BL não informado.", "CRITICAL", "Informe o número do BL."));
        c.add(has(b.shipper()) ? pass("Shipper", "Shipper informado.", "CRITICAL")
                : fail("Shipper", "Shipper não informado.", "CRITICAL", "Informe o embarcador."));
        c.add(has(b.consignee()) ? pass("Consignee", "Consignee informado.", "CRITICAL")
                : fail("Consignee", "Consignee não informado.", "CRITICAL", "Informe o consignatário."));
        c.add(has(b.vessel()) ? pass("Navio", "Navio " + b.vessel() + ".", "HIGH")
                : fail("Navio", "Navio não informado.", "HIGH", "Informe o navio."));
        c.add(has(b.voyage()) ? pass("Viagem", "Viagem " + b.voyage() + ".", "HIGH")
                : fail("Viagem", "Viagem não informada.", "HIGH", "Informe o número da viagem."));
        c.add(port("Porto de embarque", b.portLoading(), portExists));
        c.add(port("Porto de descarga", b.portDischarge(), portExists));
        c.add(containers(b.containers()));
        c.add(nz(b.grossWeight()).signum() > 0 && nz(b.measurement()).signum() >= 0
                ? pass("Peso e medição", "Peso bruto e medição válidos.", "HIGH")
                : fail("Peso e medição", "Peso bruto deve ser maior que zero e medição não negativa.", "HIGH",
                        "Informe o peso bruto (kg) e a medição (m³)."));
        c.add(has(b.freightTerms()) ? pass("Termos de frete", BlType.freightLabel(b.freightTerms()) + ".", "MEDIUM")
                : fail("Termos de frete", "Termos de frete não informados.", "MEDIUM",
                        "Informe PREPAID ou COLLECT."));
        if (b.shippedOnBoard() == null || b.issueDate() == null) {
            c.add(warn("Embarque a bordo", "Datas de embarque a bordo e emissão não informadas.", "MEDIUM",
                    "Informe as duas datas."));
        } else {
            c.add(!b.shippedOnBoard().isAfter(b.issueDate())
                    ? pass("Embarque a bordo", "Embarque a bordo não posterior à emissão.", "MEDIUM")
                    : fail("Embarque a bordo", "A data de embarque a bordo é posterior à emissão.", "MEDIUM",
                            "Revise as datas."));
        }
        c.add(has(b.description()) ? pass("Descrição da carga", "Descrição informada.", "MEDIUM")
                : fail("Descrição da carga", "Descrição da carga não informada.", "MEDIUM",
                        "Descreva a carga."));
        c.add(b.type() == BlType.SWB && b.status() == BlStatus.SURRENDERED
                ? fail("Tipo × status", "Sea Waybill não pode ser surrendered.", "HIGH",
                        "Use OBL ou TBL para surrender.")
                : pass("Tipo × status", "Tipo e status coerentes.", "HIGH"));
        if (invoice == null) {
            c.add(warn("Consignee × invoice", "Sem invoice vinculada para conferir o consignee.", "MEDIUM", null));
            c.add(warn("Portos × invoice", "Sem invoice vinculada para conferir os portos.", "MEDIUM", null));
            c.add(warn("Peso × packing list", "Sem invoice vinculada para conferir o peso.", "HIGH", null));
        } else {
            c.add(same(b.consignee(), invoice.buyerName())
                    ? pass("Consignee × invoice", "Consignee igual ao comprador da invoice.", "MEDIUM")
                    : warn("Consignee × invoice", "Consignee difere do comprador da invoice ("
                            + nvl(invoice.buyerName()) + ").", "MEDIUM", "Confira o consignatário."));
            boolean portsOk = same(b.portLoading(), invoice.portOrigin())
                    && same(b.portDischarge(), invoice.portDestination());
            c.add(portsOk ? pass("Portos × invoice", "Portos coincidem com a invoice.", "MEDIUM")
                    : warn("Portos × invoice", "Portos do BL diferem dos da invoice.", "MEDIUM",
                            "Confira os portos de embarque e descarga."));
            c.add(weightCheck(b, invoice));
        }
        boolean linked = b.exportId() != null && b.invoiceId() != null && b.dueId() != null;
        c.add(linked ? pass("Vínculos", "Exportação, invoice e DU-E vinculadas.", "LOW")
                : warn("Vínculos", "Exportação, invoice e/ou DU-E não vinculadas.", "LOW",
                        "Vincule os documentos da exportação."));
        return new Evaluation(c, score(c), c.stream().anyMatch(k -> "fail".equals(k.status())
                && "CRITICAL".equals(k.severity())));
    }

    private static Check weightCheck(BillOfLading b, InvoiceFacts invoice) {
        BigDecimal pack = invoice.packingGrossWeight();
        if (pack == null || pack.signum() <= 0) {
            return warn("Peso × packing list", "A invoice não possui packing list com peso para comparar.", "HIGH",
                    null);
        }
        BigDecimal pct = discrepancy(b.grossWeight(), pack);
        String msg = "Divergência de " + pct.toPlainString() + "% em relação à packing list.";
        if (pct.compareTo(BigDecimal.ONE) <= 0) {
            return pass("Peso × packing list", msg, "HIGH");
        }
        if (pct.compareTo(BigDecimal.valueOf(3)) <= 0) {
            return warn("Peso × packing list", msg, "HIGH", "Confira o peso bruto.");
        }
        return fail("Peso × packing list", msg, "HIGH", "Corrija o peso bruto do BL ou da packing list.");
    }

    private static Check containers(List<String> list) {
        if (list == null || list.isEmpty()) {
            return fail("Containers", "Nenhum container informado.", "HIGH", "Informe os containers (ISO 6346).");
        }
        List<String> bad = list.stream().filter(x -> !isValidContainer(x)).toList();
        if (!bad.isEmpty()) {
            return fail("Containers", "Container(s) fora do padrão ISO 6346: " + String.join(", ", bad) + ".",
                    "HIGH", "Revise o código e o dígito verificador.");
        }
        Set<String> dup = duplicates(list);
        if (!dup.isEmpty()) {
            return fail("Containers", "Container(s) repetido(s): " + String.join(", ", dup) + ".", "HIGH",
                    "Remova as repetições.");
        }
        return pass("Containers", list.size() + " container(s) válido(s).", "HIGH");
    }

    private static Check port(String name, String value, Predicate<String> exists) {
        if (!has(value)) {
            return fail(name, name + " não informado.", "HIGH", "Informe o porto.");
        }
        return exists.test(value) ? pass(name, value + " encontrado na referência.", "HIGH")
                : fail(name, "Porto \"" + value + "\" não encontrado na referência.", "HIGH",
                        "Selecione um porto cadastrado.");
    }

    public static int weight(String severity) {
        return PackValidator.weight(severity);
    }

    private static int score(List<Check> checks) {
        int total = 0;
        int ok = 0;
        for (Check k : checks) {
            int w = weight(k.severity());
            total += w;
            if ("pass".equals(k.status())) {
                ok += w;
            }
        }
        return total == 0 ? 0 : Math.round(100f * ok / total);
    }

    private static boolean same(String a, String b) {
        return has(a) && has(b) && norm(a).equals(norm(b));
    }

    private static String norm(String s) {
        return s.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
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

    private static String nvl(String s) {
        return s == null ? "" : s;
    }

    private static boolean has(String s) {
        return s != null && !s.isBlank();
    }
}
