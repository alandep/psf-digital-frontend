package com.eip.modules.customs.domain.model;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import com.eip.modules.customs.domain.model.ReModel.Divergence;
import com.eip.modules.customs.domain.model.ReModel.Document;
import com.eip.modules.customs.domain.model.ReModel.Evaluation;
import com.eip.modules.customs.domain.model.ReModel.Item;
import com.eip.modules.customs.domain.model.ReModel.LegalEntityRef;
import com.eip.modules.customs.domain.model.ReModel.Re;
import com.eip.modules.customs.domain.model.ReModel.ReferenceData;

/**
 * Conferencia deterministica do RE com os cadastros atuais (sem IA). Gera divergencias com
 * confianca 100 e dois scores:
 * <ul>
 * <li>{@code migrationScore}: completude para virar DU-E (% de campos/itens obrigatorios corretos);</li>
 * <li>{@code consistencyScore}: 100 menos a penalidade das divergencias (HIGH 25, MEDIUM 10, LOW 3), minimo 0.</li>
 * </ul>
 * Status: DIVERGENTE se houver divergencia HIGH; senao VALIDADO (MEDIUM/LOW seguem listadas).
 */
public final class ReValidator {

    public static final Set<String> INCOTERMS = Set.of("EXW", "FCA", "CPT", "CIP", "DAP", "DPU", "DDP", "FAS",
            "FOB", "CFR", "CIF");
    public static final Set<String> MODAIS = Set.of("MARITIMO", "AEREO", "RODOVIARIO", "FERROVIARIO", "FLUVIAL",
            "POSTAL", "MULTIMODAL");
    public static final Set<String> UNIDADES = Set.of("TON", "KG", "SC60", "UN", "L", "M3", "CX", "FD");
    public static final Set<String> MOEDAS = Set.of("USD", "EUR", "BRL", "CNY", "GBP", "JPY");

    private static final BigDecimal TOLERANCE = new BigDecimal("0.01");

    private ReValidator() {
    }

    public static Evaluation evaluate(Re re, List<Item> items, List<Document> documents, ReferenceData ref) {
        List<Divergence> out = new ArrayList<>();
        int[] completeness = {0, 0}; // {ok, total}

        checkExporter(re, ref, out, completeness);
        required(re.reNumber(), "reNumber", completeness);
        checkClient(re, ref, out, completeness);
        checkCountry(re, ref, out, completeness);
        checkPort(re, ref, out, completeness);
        checkIncoterm(re, out, completeness);
        checkMode(re, out, completeness);
        checkCurrency(re, out, completeness);
        completeness[1]++;
        if (re.totalValue() != null && re.totalValue().signum() > 0) {
            completeness[0]++;
        } else {
            add(out, "totalValue", str(re.totalValue()), null, "HIGH", "Informe o valor total do RE (maior que zero).");
        }
        checkItems(re, items, ref, out, completeness);
        checkDocuments(documents, out);

        int penalty = out.stream().mapToInt(d -> penalty(d.severity())).sum();
        int consistency = Math.max(0, 100 - penalty);
        int migration = completeness[1] == 0 ? 0 : Math.round(100f * completeness[0] / completeness[1]);
        boolean high = out.stream().anyMatch(d -> "HIGH".equals(d.severity()));
        return new Evaluation(List.copyOf(out), migration, consistency,
                high ? ReStatus.DIVERGENTE : ReStatus.VALIDADO);
    }

    // ------------------------------------------------------------------ regras

    private static void checkExporter(Re re, ReferenceData ref, List<Divergence> out, int[] c) {
        String digits = digits(re.exporterCnpj());
        required(re.exporterName(), "exporterName", c);
        c[1]++;
        if (digits.length() != 14 || !validCnpj(digits)) {
            add(out, "exporterCnpj", re.exporterCnpj(), null, "HIGH", "CNPJ do exportador inválido. Informe 14 dígitos válidos.");
            return;
        }
        List<LegalEntityRef> entities = ref.legalEntities();
        if (entities.isEmpty()) {
            c[0]++;
            add(out, "exporterCnpj", re.exporterCnpj(), null, "LOW",
                    "A organização não tem entidade legal cadastrada para conferir o exportador.");
            return;
        }
        LegalEntityRef match = entities.stream().filter(e -> digits.equals(e.cnpjDigits())).findFirst().orElse(null);
        if (match == null) {
            String current = entities.get(0).cnpjDigits();
            add(out, "exporterCnpj", re.exporterCnpj(), current, "HIGH",
                    "O CNPJ do RE não é de uma entidade legal da organização. Use " + current + " ou cadastre a entidade.");
            return;
        }
        c[0]++;
        if (!blank(re.exporterName()) && !norm(re.exporterName()).equals(norm(match.razaoSocial()))) {
            add(out, "exporterName", re.exporterName(), match.razaoSocial(), "LOW",
                    "Razão social diferente do cadastro atual. Atualize para " + match.razaoSocial() + ".");
        }
    }

    private static void checkClient(Re re, ReferenceData ref, List<Divergence> out, int[] c) {
        c[1]++;
        if (blank(re.clientName())) {
            add(out, "clientName", null, null, "HIGH", "Informe o cliente (importador).");
        } else if (!ref.clientFound()) {
            c[0]++;
            add(out, "clientName", re.clientName(), null, "MEDIUM",
                    "Cliente não encontrado no CRM. Cadastre o importador ou selecione um existente.");
        } else {
            c[0]++;
        }
    }

    private static void checkCountry(Re re, ReferenceData ref, List<Divergence> out, int[] c) {
        c[1]++;
        if (blank(re.destinationCountry())) {
            add(out, "destinationCountry", null, null, "HIGH", "Informe o país de destino.");
        } else if (!ref.countryFound()) {
            add(out, "destinationCountry", re.destinationCountry(), null, "HIGH",
                    "País não consta no cadastro de países. Selecione um país da lista.");
        } else {
            c[0]++;
        }
    }

    private static void checkPort(Re re, ReferenceData ref, List<Divergence> out, int[] c) {
        c[1]++;
        if (blank(re.portOrigin())) {
            add(out, "portOrigin", null, null, "HIGH", "Informe o porto de origem.");
        } else if (!ref.portFound()) {
            add(out, "portOrigin", re.portOrigin(), null, "MEDIUM",
                    "Porto não consta nos cadastros de referência. Selecione um porto da lista.");
        } else {
            c[0]++;
        }
    }

    private static void checkIncoterm(Re re, List<Divergence> out, int[] c) {
        c[1]++;
        String v = upper(re.incoterm());
        if (blank(v)) {
            add(out, "incoterm", null, null, "HIGH", "Informe o Incoterm 2020.");
        } else if (!INCOTERMS.contains(v)) {
            add(out, "incoterm", re.incoterm(), null, "HIGH",
                    "Incoterm fora da lista do Incoterms 2020: " + String.join(", ", INCOTERMS.stream().sorted().toList()) + ".");
        } else {
            c[0]++;
        }
    }

    private static void checkMode(Re re, List<Divergence> out, int[] c) {
        c[1]++;
        String v = upper(re.transportMode());
        if (blank(v)) {
            add(out, "transportMode", null, null, "HIGH", "Informe o modal de transporte.");
        } else if (!MODAIS.contains(v)) {
            add(out, "transportMode", re.transportMode(), null, "MEDIUM", "Modal fora da lista de modais cadastrados.");
        } else {
            c[0]++;
        }
    }

    private static void checkCurrency(Re re, List<Divergence> out, int[] c) {
        c[1]++;
        String v = upper(re.currency());
        if (blank(v)) {
            add(out, "currency", null, null, "HIGH", "Informe a moeda.");
        } else if (!MOEDAS.contains(v)) {
            add(out, "currency", re.currency(), null, "MEDIUM", "Moeda fora da lista de moedas cadastradas.");
        } else {
            c[0]++;
        }
    }

    private static void checkItems(Re re, List<Item> items, ReferenceData ref, List<Divergence> out, int[] c) {
        c[1]++;
        if (items.isEmpty()) {
            add(out, "itens", null, null, "HIGH", "O RE não tem itens. Informe ao menos um produto.");
            return;
        }
        c[0]++;
        BigDecimal sum = BigDecimal.ZERO;
        int n = 0;
        for (Item it : items) {
            n++;
            String p = "itens[" + n + "]";
            required(it.productName(), p + ".productName", c);
            if (blank(it.productName())) {
                add(out, p + ".productName", null, null, "HIGH", "Informe o nome do produto do item " + n + ".");
            }
            checkNcm(it, p, ref, out, c);
            positive(it.quantity(), p + ".quantity", "Quantidade do item " + n + " deve ser maior que zero.", "HIGH", out, c);
            c[1]++;
            String unit = upper(it.unit());
            if (blank(unit)) {
                add(out, p + ".unit", null, null, "HIGH", "Informe a unidade do item " + n + ".");
            } else if (!UNIDADES.contains(unit)) {
                add(out, p + ".unit", it.unit(), null, "MEDIUM", "Unidade fora da lista de unidades cadastradas.");
            } else {
                c[0]++;
            }
            positive(it.value(), p + ".value", "Valor do item " + n + " deve ser maior que zero.", "HIGH", out, c);
            positive(it.netWeightKg(), p + ".netWeightKg", "Peso líquido do item " + n + " deve ser maior que zero.", "MEDIUM", out, c);
            positive(it.grossWeightKg(), p + ".grossWeightKg", "Peso bruto do item " + n + " deve ser maior que zero.", "MEDIUM", out, c);
            if (it.netWeightKg() != null && it.grossWeightKg() != null
                    && it.netWeightKg().compareTo(it.grossWeightKg()) > 0) {
                add(out, p + ".netWeightKg", str(it.netWeightKg()), str(it.grossWeightKg()), "HIGH",
                        "Peso líquido maior que o peso bruto no item " + n + ".");
            }
            if (it.value() != null) {
                sum = sum.add(it.value());
            }
        }
        if (re.totalValue() != null && sum.subtract(re.totalValue()).abs().compareTo(TOLERANCE) > 0) {
            add(out, "totalValue", str(re.totalValue()), sum.toPlainString(), "MEDIUM",
                    "O valor total difere da soma dos itens (" + sum.toPlainString() + ").");
        }
    }

    private static void checkNcm(Item it, String p, ReferenceData ref, List<Divergence> out, int[] c) {
        c[1]++;
        String ncm = digits(it.ncm());
        if (ncm.length() != 8 || (it.ncm() != null && !it.ncm().trim().matches("[0-9.\\s]+"))) {
            add(out, p + ".ncm", it.ncm(), null, "HIGH", "NCM deve ter 8 dígitos.");
            return;
        }
        c[0]++;
        if (ref.ncmCatalogAvailable() && !ref.knownNcms().contains(ncm)) {
            add(out, p + ".ncm", it.ncm(), null, "MEDIUM",
                    "NCM sem classificação cadastrada na organização. Classifique o produto no módulo de NCM.");
        }
    }

    private static void checkDocuments(List<Document> documents, List<Divergence> out) {
        for (Document d : documents) {
            if ("EXPIRED".equals(d.status())) {
                add(out, "documentos", d.docType() + (blank(d.docNumber()) ? "" : " " + d.docNumber()), null, "MEDIUM",
                        "Documento vencido. Providencie a renovação antes de converter em DU-E.");
            }
        }
    }

    // ------------------------------------------------------------------ utilitarios

    private static void positive(BigDecimal v, String field, String msg, String severity, List<Divergence> out,
            int[] c) {
        c[1]++;
        if (v == null || v.signum() <= 0) {
            add(out, field, str(v), null, severity, msg);
        } else {
            c[0]++;
        }
    }

    private static void required(String v, String field, int[] c) {
        c[1]++;
        if (!blank(v)) {
            c[0]++;
        }
    }

    private static void add(List<Divergence> out, String field, String reValue, String current, String severity,
            String suggestion) {
        out.add(new Divergence(field, reValue, current, severity, suggestion, 100));
    }

    private static int penalty(String severity) {
        return switch (severity) {
            case "HIGH" -> 25;
            case "MEDIUM" -> 10;
            default -> 3;
        };
    }

    public static boolean validCnpj(String digits) {
        if (digits == null || digits.length() != 14 || digits.chars().distinct().count() == 1) {
            return false;
        }
        return digit(digits, 12) == digits.charAt(12) - '0' && digit(digits, 13) == digits.charAt(13) - '0';
    }

    private static int digit(String d, int len) {
        int[] w = len == 12 ? new int[] {5, 4, 3, 2, 9, 8, 7, 6, 5, 4, 3, 2}
                : new int[] {6, 5, 4, 3, 2, 9, 8, 7, 6, 5, 4, 3, 2};
        int sum = 0;
        for (int i = 0; i < len; i++) {
            sum += (d.charAt(i) - '0') * w[i];
        }
        int r = sum % 11;
        return r < 2 ? 0 : 11 - r;
    }

    public static String digits(String s) {
        return s == null ? "" : s.replaceAll("\\D", "");
    }

    private static String norm(String s) {
        return s == null ? "" : s.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    private static String upper(String s) {
        return s == null ? "" : s.trim().toUpperCase(Locale.ROOT);
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }

    private static String str(BigDecimal v) {
        return v == null ? null : v.toPlainString();
    }
}
