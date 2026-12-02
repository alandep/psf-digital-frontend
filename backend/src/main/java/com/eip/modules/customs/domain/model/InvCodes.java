package com.eip.modules.customs.domain.model;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/** Codigos e rotulos de forma de pagamento, condicao de venda e Incoterms 2020. */
public final class InvCodes {

    public static final Map<String, String> PAYMENT_METHODS = new LinkedHashMap<>();
    public static final Map<String, String> SALE_CONDITIONS = new LinkedHashMap<>();
    public static final Set<String> INCOTERMS = Set.of("EXW", "FCA", "FAS", "FOB", "CFR", "CIF", "CPT", "CIP",
            "DAP", "DPU", "DDP");

    static {
        PAYMENT_METHODS.put("CARTA_CREDITO", "Carta de Crédito (L/C)");
        PAYMENT_METHODS.put("PAGAMENTO_ANTECIPADO", "Pagamento Antecipado");
        PAYMENT_METHODS.put("COBRANCA_DOCUMENTARIA", "Cobrança Documentária");
        PAYMENT_METHODS.put("REMESSA_SEM_SAQUE", "Remessa sem Saque (Open Account)");
        PAYMENT_METHODS.put("CONSIGNACAO", "Consignação");
        SALE_CONDITIONS.put("A_VISTA", "À vista");
        SALE_CONDITIONS.put("A_PRAZO_30", "A prazo - 30 dias");
        SALE_CONDITIONS.put("A_PRAZO_60", "A prazo - 60 dias");
        SALE_CONDITIONS.put("A_PRAZO_90", "A prazo - 90 dias");
        SALE_CONDITIONS.put("A_PRAZO_120", "A prazo - 120 dias");
    }

    private InvCodes() {
    }

    public static String paymentLabel(String code) {
        return code == null ? "" : PAYMENT_METHODS.getOrDefault(code, code);
    }

    public static String saleLabel(String code) {
        return code == null ? "" : SALE_CONDITIONS.getOrDefault(code, code);
    }
}
