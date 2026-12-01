package com.eip.modules.customs.domain.model;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import com.eip.modules.customs.domain.model.DueModel.Attribute;
import com.eip.modules.customs.domain.model.DueModel.Document;
import com.eip.modules.customs.domain.model.DueModel.Due;
import com.eip.modules.customs.domain.model.DueModel.Evaluation;
import com.eip.modules.customs.domain.model.DueModel.Item;
import com.eip.modules.customs.domain.model.DueModel.Validation;

/**
 * Validacoes deterministicas, score de conformidade e completude (secao 4 do contrato).
 * Score = 100 x pesos aprovados / pesos totais (CRITICAL 4, HIGH 3, MEDIUM 2, LOW 1).
 * Somente {@code pass} conta como aprovado; {@code warning} e {@code fail} nao.
 */
public final class DueValidator {

    public static final Set<String> INCOTERMS_2020 =
            Set.of("EXW", "FCA", "FAS", "FOB", "CFR", "CIF", "CPT", "CIP", "DAP", "DPU", "DDP");

    private DueValidator() {
    }

    public static int weight(String severity) {
        return switch (severity) {
            case "CRITICAL" -> 4;
            case "HIGH" -> 3;
            case "MEDIUM" -> 2;
            default -> 1;
        };
    }

    public static Evaluation evaluate(Due due, List<Item> items, List<Attribute> attributes,
            List<Document> documents) {
        List<Validation> v = new ArrayList<>();

        boolean cnpjOk = isValidCnpj(due.exporterCnpj());
        boolean exporterNameOk = notBlank(due.exporterName());
        v.add(check("exportador", "Exportador e CNPJ", "CRITICAL", exporterNameOk && cnpjOk,
                "Exportador e CNPJ válidos.",
                !exporterNameOk ? "Exportador não informado." : "CNPJ do exportador ausente ou inválido.",
                "Informe a razão social e um CNPJ válido (14 dígitos com dígitos verificadores)."));
        v.add(check("importador", "Importador", "HIGH", notBlank(due.importerName()),
                "Importador informado.", "Importador não informado.", "Informe o nome do importador."));
        v.add(check("pais-destino", "País de destino", "HIGH", notBlank(due.destinationCountry()),
                "País de destino informado.", "País de destino não informado.", "Informe o país de destino."));
        v.add(check("porto-origem", "Porto de origem", "MEDIUM", notBlank(due.portOrigin()),
                "Porto de origem informado.", "Porto de origem não informado.", "Informe o porto/recinto de origem."));
        String inc = due.incoterm() == null ? "" : due.incoterm().trim().toUpperCase(java.util.Locale.ROOT);
        v.add(check("incoterm", "Incoterm", "MEDIUM", INCOTERMS_2020.contains(inc),
                "Incoterm válido (Incoterms 2020).",
                inc.isEmpty() ? "Incoterm não informado." : "Incoterm \"" + due.incoterm() + "\" não é Incoterms 2020.",
                "Use um dos códigos: " + String.join(", ", new java.util.TreeSet<>(INCOTERMS_2020)) + "."));

        boolean hasItems = !items.isEmpty();
        v.add(check("itens", "Itens da DU-E", "CRITICAL", hasItems, "A DU-E possui " + items.size() + " item(ns).",
                "A DU-E não possui itens.", "Adicione ao menos um item."));
        boolean ncmOk = hasItems && items.stream().allMatch(i -> i.ncm() != null && i.ncm().matches("\\d{8}"));
        v.add(check("ncm", "NCM dos itens", "CRITICAL", ncmOk, "Todos os itens têm NCM de 8 dígitos.",
                "Há itens sem NCM de 8 dígitos.", "Informe o NCM com 8 dígitos numéricos em cada item."));
        boolean qtyOk = hasItems && items.stream().allMatch(i -> positive(i.quantity()) && positive(i.unitPrice()));
        v.add(check("quantidade-preco", "Quantidade e preço", "HIGH", qtyOk,
                "Quantidade e preço unitário positivos em todos os itens.",
                "Há itens com quantidade ou preço unitário zerado.", "Informe quantidade e preço maiores que zero."));
        boolean weightOk = hasItems && items.stream().allMatch(i -> positive(i.netWeightKg())
                && i.grossWeightKg() != null && i.netWeightKg().compareTo(i.grossWeightKg()) <= 0);
        v.add(check("pesos", "Pesos líquido e bruto", "HIGH", weightOk,
                "Peso líquido positivo e não superior ao bruto.",
                "Há itens com peso líquido zerado ou maior que o bruto.",
                "Revise os pesos (kg): líquido > 0 e líquido ≤ bruto."));
        BigDecimal sum = items.stream().map(i -> nz(i.totalValue())).reduce(BigDecimal.ZERO, BigDecimal::add);
        boolean totalOk = hasItems && nz(due.totalValue()).compareTo(sum) == 0;
        v.add(check("total", "Valor total", "MEDIUM", totalOk, "Total confere com a soma dos itens.",
                "Total (" + nz(due.totalValue()).toPlainString() + ") difere da soma dos itens ("
                        + sum.toPlainString() + ").",
                "Ajuste o valor total para a soma dos itens."));

        boolean invoice = linked(documents, "COMMERCIAL_INVOICE");
        boolean packing = linked(documents, "PACKING_LIST");
        v.add(check("invoice", "Invoice comercial", "HIGH", invoice, "Invoice vinculada.",
                "Nenhuma invoice comercial vinculada.", "Anexe a invoice comercial."));
        v.add(checkWarn("packing-list", "Packing list", "MEDIUM", packing, "Packing list vinculada.",
                "Nenhuma packing list vinculada.", "Anexe a packing list."));
        boolean noExpired = documents.stream().noneMatch(d -> "EXPIRED".equals(d.status()));
        v.add(check("documento-vencido", "Documentos vencidos", "HIGH", noExpired,
                "Nenhum documento vencido.", "Há documento(s) vencido(s) vinculado(s).",
                "Substitua os documentos vencidos."));
        long missingAttrs = attributes.stream().filter(a -> a.required() && !notBlank(a.value())).count();
        v.add(check("atributos", "Atributos obrigatórios", "HIGH", missingAttrs == 0,
                "Atributos obrigatórios preenchidos.", missingAttrs + " atributo(s) obrigatório(s) sem valor.",
                "Preencha os atributos obrigatórios por NCM."));

        int total = 0;
        int approved = 0;
        for (Validation x : v) {
            int w = weight(x.severity());
            total += w;
            if ("pass".equals(x.status())) {
                approved += w;
            }
        }
        int score = total == 0 ? 0 : (int) Math.round(100.0 * approved / total);
        return new Evaluation(List.copyOf(v), score, 100 - score, completion(due, items, invoice));
    }

    /** Completude: % dos campos e colecoes obrigatorios preenchidos. */
    static int completion(Due d, List<Item> items, boolean invoiceLinked) {
        boolean[] req = {notBlank(d.exporterName()), notBlank(d.exporterCnpj()), notBlank(d.importerName()),
                notBlank(d.destinationCountry()), notBlank(d.portOrigin()), notBlank(d.portDestination()),
                notBlank(d.incoterm()), notBlank(d.transportMode()), notBlank(d.invoiceNumber()),
                notBlank(d.currency()), !items.isEmpty(),
                !items.isEmpty() && items.stream().allMatch(i -> i.ncm() != null && i.ncm().matches("\\d{8}")),
                invoiceLinked};
        int filled = 0;
        for (boolean b : req) {
            if (b) {
                filled++;
            }
        }
        return (int) Math.round(100.0 * filled / req.length);
    }

    public static boolean isValidCnpj(String raw) {
        if (raw == null) {
            return false;
        }
        String c = raw.replaceAll("\\D", "");
        if (c.length() != 14 || c.chars().distinct().count() == 1) {
            return false;
        }
        int[] w1 = {5, 4, 3, 2, 9, 8, 7, 6, 5, 4, 3, 2};
        int[] w2 = {6, 5, 4, 3, 2, 9, 8, 7, 6, 5, 4, 3, 2};
        return digit(c, w1) == c.charAt(12) - '0' && digit(c, w2) == c.charAt(13) - '0';
    }

    private static int digit(String c, int[] w) {
        int s = 0;
        for (int i = 0; i < w.length; i++) {
            s += (c.charAt(i) - '0') * w[i];
        }
        int r = s % 11;
        return r < 2 ? 0 : 11 - r;
    }

    private static boolean linked(List<Document> docs, String type) {
        return docs.stream().anyMatch(d -> type.equals(d.docType()) && !"MISSING".equals(d.status()));
    }

    private static Validation check(String id, String name, String severity, boolean ok, String passMsg,
            String failMsg, String suggestion) {
        return new Validation(id, name, ok ? "pass" : "fail", severity, ok ? passMsg : failMsg,
                ok ? "" : suggestion);
    }

    private static Validation checkWarn(String id, String name, String severity, boolean ok, String passMsg,
            String failMsg, String suggestion) {
        return new Validation(id, name, ok ? "pass" : "warning", severity, ok ? passMsg : failMsg,
                ok ? "" : suggestion);
    }

    private static boolean notBlank(String s) {
        return s != null && !s.isBlank();
    }

    private static boolean positive(BigDecimal n) {
        return n != null && n.signum() > 0;
    }

    private static BigDecimal nz(BigDecimal n) {
        return n == null ? BigDecimal.ZERO : n;
    }
}
