package com.eip.modules.customs.domain.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

import com.eip.modules.customs.domain.model.InvModel.Check;
import com.eip.modules.customs.domain.model.InvModel.Evaluation;
import com.eip.modules.customs.domain.model.InvModel.Invoice;
import com.eip.modules.customs.domain.model.InvModel.Item;
import com.eip.modules.customs.domain.model.InvModel.ReferenceData;
import com.eip.modules.customs.domain.model.InvModel.Totals;

/**
 * Totais e validacao deterministica da invoice (contrato secoes 2 e 3). Score = 100 x pesos aprovados / total
 * (CRITICAL 4, HIGH 3, MEDIUM 2, LOW 1); somente "pass" conta como aprovado.
 */
public final class InvValidator {

    private InvValidator() {
    }

    // ------------------------------------------------------------------ totais

    public static BigDecimal lineTotal(BigDecimal quantity, BigDecimal unitPrice) {
        return nz(quantity).multiply(nz(unitPrice)).setScale(2, RoundingMode.HALF_UP);
    }

    /** subtotal = soma dos itens; total = subtotal + frete + seguro + outras - desconto (nunca negativo). */
    public static Totals totals(List<Item> items, BigDecimal freight, BigDecimal insurance, BigDecimal other,
            BigDecimal discount) {
        BigDecimal sub = BigDecimal.ZERO;
        BigDecimal net = BigDecimal.ZERO;
        BigDecimal gross = BigDecimal.ZERO;
        BigDecimal qty = BigDecimal.ZERO;
        for (Item i : items) {
            sub = sub.add(lineTotal(i.quantity(), i.unitPrice()));
            net = net.add(nz(i.netWeightKg()));
            gross = gross.add(nz(i.grossWeightKg()));
            qty = qty.add(nz(i.quantity()));
        }
        BigDecimal total = sub.add(nz(freight)).add(nz(insurance)).add(nz(other)).subtract(nz(discount));
        if (total.signum() < 0) {
            total = BigDecimal.ZERO;
        }
        return new Totals(sub.setScale(2, RoundingMode.HALF_UP), total.setScale(2, RoundingMode.HALF_UP),
                net.setScale(3, RoundingMode.HALF_UP), gross.setScale(3, RoundingMode.HALF_UP),
                qty.setScale(3, RoundingMode.HALF_UP));
    }

    // ------------------------------------------------------------------ CNPJ

    public static boolean validCnpj(String raw) {
        if (raw == null) {
            return false;
        }
        String d = raw.replaceAll("\\D", "");
        if (d.length() != 14 || d.chars().distinct().count() == 1) {
            return false;
        }
        return digit(d, 12) == d.charAt(12) - '0' && digit(d, 13) == d.charAt(13) - '0';
    }

    private static int digit(String d, int len) {
        int sum = 0;
        int w = len - 7;
        for (int i = 0; i < len; i++) {
            sum += (d.charAt(i) - '0') * w;
            w = w == 2 ? 9 : w - 1;
        }
        int r = sum % 11;
        return r < 2 ? 0 : 11 - r;
    }

    // ------------------------------------------------------------------ avaliacao

    public static Evaluation evaluate(Invoice inv, List<Item> items, ReferenceData ref) {
        List<Check> checks = new ArrayList<>();
        boolean exporterOk = has(inv.exporterName());
        checks.add(exporterOk && validCnpj(inv.exporterCnpj())
                ? pass("Exportador e CNPJ", "Exportador informado com CNPJ válido.", "CRITICAL")
                : fail("Exportador e CNPJ", "Exportador ausente ou CNPJ inválido.", "CRITICAL",
                        "Informe a razão social e um CNPJ válido do exportador."));
        checks.add(inv.buyerId() != null && ref.buyerKnown()
                ? pass("Comprador (CRM)", "Comprador cadastrado no CRM.", "HIGH")
                : fail("Comprador (CRM)", "Comprador não vinculado a um cliente do CRM.", "HIGH",
                        "Selecione o comprador a partir do cadastro de clientes."));
        checks.add(has(inv.buyerAddress()) ? pass("Endereço do comprador", "Endereço informado.", "MEDIUM")
                : fail("Endereço do comprador", "Endereço do comprador não informado.", "MEDIUM",
                        "Preencha o endereço completo do comprador."));
        checks.add(ref.countryKnown() ? pass("País do comprador", "País reconhecido.", "HIGH")
                : fail("País do comprador", "País ausente ou inexistente no cadastro de países.", "HIGH",
                        "Informe o código ISO2 de um país cadastrado."));
        checks.add(has(inv.portOrigin()) && has(inv.portDestination())
                ? pass("Portos", "Portos de origem e destino informados.", "MEDIUM")
                : fail("Portos", "Porto de origem ou destino não informado.", "MEDIUM",
                        "Selecione os portos nas referências."));
        String inco = inv.incoterm() == null ? "" : inv.incoterm().trim().toUpperCase();
        checks.add(InvCodes.INCOTERMS.contains(inco)
                ? pass("Incoterm 2020", "Incoterm " + inco + " válido.", "HIGH")
                : fail("Incoterm 2020", "Incoterm ausente ou fora da lista Incoterms 2020.", "HIGH",
                        "Escolha um Incoterm 2020 (ex.: FOB, CIF, FCA)."));
        checks.add(incotermCoherence(inco, inv));
        checks.add(has(inv.paymentMethod()) && InvCodes.PAYMENT_METHODS.containsKey(inv.paymentMethod())
                ? pass("Forma de pagamento", "Forma de pagamento informada.", "MEDIUM")
                : fail("Forma de pagamento", "Forma de pagamento não informada.", "MEDIUM",
                        "Selecione a forma de pagamento."));
        checks.add(validCurrency(inv.currency()) ? pass("Moeda", "Moeda ISO 4217 válida.", "HIGH")
                : fail("Moeda", "Moeda ausente ou inválida.", "HIGH", "Informe um código ISO 4217 (ex.: USD)."));

        if (items.isEmpty()) {
            checks.add(fail("Itens", "A invoice não possui itens.", "CRITICAL", "Adicione ao menos um item."));
        } else {
            checks.add(pass("Itens", items.size() + " item(ns) informado(s).", "CRITICAL"));
            checks.add(all(items, i -> i.ncm() != null && i.ncm().replaceAll("\\D", "").length() == 8, "NCM dos itens",
                    "Todos os itens possuem NCM de 8 dígitos.", "Há itens sem NCM de 8 dígitos.", "CRITICAL",
                    "Preencha a NCM com 8 dígitos em cada item."));
            checks.add(all(items, i -> nz(i.quantity()).signum() > 0 && nz(i.unitPrice()).signum() > 0,
                    "Quantidade e preço", "Quantidade e preço unitário positivos.",
                    "Há itens com quantidade ou preço zerado.", "HIGH", "Informe quantidade e preço maiores que zero."));
            checks.add(all(items, i -> nz(i.netWeightKg()).compareTo(nz(i.grossWeightKg())) <= 0, "Pesos dos itens",
                    "Peso líquido menor ou igual ao bruto.", "Há itens com peso líquido maior que o bruto.", "HIGH",
                    "Corrija os pesos: o líquido não pode exceder o bruto."));
            checks.add(all(items, i -> has(i.commercialDescription()), "Descrição comercial",
                    "Todos os itens possuem descrição comercial.", "Há itens sem descrição comercial.", "MEDIUM",
                    "Preencha a descrição comercial de cada item."));
        }
        checks.add(nz(inv.totalValue()).signum() > 0 ? pass("Valor total", "Total maior que zero.", "CRITICAL")
                : fail("Valor total", "O valor total deve ser maior que zero.", "CRITICAL",
                        "Adicione itens com quantidade e preço."));
        if (validCurrency(inv.currency()) && !"BRL".equalsIgnoreCase(inv.currency())
                && (inv.exchangeRate() == null || inv.exchangeRate().signum() <= 0)) {
            checks.add(new Check("Taxa de câmbio", "warning", "Moeda estrangeira sem taxa de câmbio informada.", "LOW",
                    "Busque a PTAX ou informe a taxa manualmente."));
        } else {
            checks.add(pass("Taxa de câmbio", "Taxa de câmbio adequada.", "LOW"));
        }
        checks.add(inv.exportId() != null || inv.dueId() != null
                ? pass("Vínculo com a operação", "Vinculada a exportação ou DU-E.", "LOW")
                : fail("Vínculo com a operação", "Sem vínculo com exportação ou DU-E.", "LOW",
                        "Vincule a invoice a uma exportação ou DU-E."));

        int total = 0;
        int approved = 0;
        boolean criticalFail = false;
        for (Check k : checks) {
            int w = weight(k.severity());
            total += w;
            if ("pass".equals(k.status())) {
                approved += w;
            } else if ("fail".equals(k.status()) && "CRITICAL".equals(k.severity())) {
                criticalFail = true;
            }
        }
        int score = total == 0 ? 0 : Math.round(100f * approved / total);
        return new Evaluation(checks, score, 100 - score, completion(inv, items), criticalFail);
    }

    static Check incotermCoherence(String inco, Invoice inv) {
        boolean freight = nz(inv.freight()).signum() > 0;
        boolean insurance = nz(inv.insurance()).signum() > 0;
        String name = "Incoterm × frete/seguro";
        switch (inco) {
            case "CIF", "CIP" -> {
                if (!freight || !insurance) {
                    return fail(name, inco + " exige frete e seguro maiores que zero.", "MEDIUM",
                            "Informe frete e seguro internacionais.");
                }
            }
            case "CFR", "CPT" -> {
                if (!freight) {
                    return fail(name, inco + " exige frete maior que zero.", "MEDIUM", "Informe o frete internacional.");
                }
            }
            case "EXW", "FCA", "FAS", "FOB" -> {
                if (freight) {
                    return new Check(name, "warning", inco + " normalmente não inclui frete internacional no preço.",
                            "MEDIUM", "Confira se o frete deve constar na invoice.");
                }
            }
            default -> {
            }
        }
        return pass(name, "Frete e seguro coerentes com o Incoterm.", "MEDIUM");
    }

    /** Percentual dos campos obrigatorios preenchidos. */
    public static int completion(Invoice inv, List<Item> items) {
        boolean[] fields = {has(inv.exporterName()), has(inv.exporterCnpj()), has(inv.buyerName()),
            has(inv.buyerAddress()), has(inv.buyerCountry()), has(inv.portOrigin()), has(inv.portDestination()),
            has(inv.incoterm()), has(inv.paymentMethod()), has(inv.saleCondition()), has(inv.currency()),
            inv.issueDate() != null, !items.isEmpty()};
        int filled = 0;
        for (boolean f : fields) {
            if (f) {
                filled++;
            }
        }
        return Math.round(100f * filled / fields.length);
    }

    public static int weight(String severity) {
        return switch (severity) {
            case "CRITICAL" -> 4;
            case "HIGH" -> 3;
            case "MEDIUM" -> 2;
            default -> 1;
        };
    }

    private static boolean validCurrency(String c) {
        if (c == null || !c.trim().matches("[A-Za-z]{3}")) {
            return false;
        }
        try {
            java.util.Currency.getInstance(c.trim().toUpperCase());
            return true;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private static Check all(List<Item> items, java.util.function.Predicate<Item> p, String name, String ok,
            String bad, String severity, String suggestion) {
        return items.stream().allMatch(p) ? pass(name, ok, severity) : fail(name, bad, severity, suggestion);
    }

    private static Check pass(String name, String msg, String sev) {
        return new Check(name, "pass", msg, sev, "");
    }

    private static Check fail(String name, String msg, String sev, String suggestion) {
        return new Check(name, "fail", msg, sev, suggestion);
    }

    private static boolean has(String s) {
        return s != null && !s.isBlank();
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }
}
