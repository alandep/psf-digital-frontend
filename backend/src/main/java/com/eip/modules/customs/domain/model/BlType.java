package com.eip.modules.customs.domain.model;

/** Tipo do Bill of Lading (OBL, SWB, TBL) e termos de frete. */
public enum BlType {
    OBL("Original Bill of Lading"),
    SWB("Sea Waybill"),
    TBL("Telex Release BL");

    private final String label;

    BlType(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    public static BlType parse(String value) {
        if (value == null || value.isBlank()) {
            return OBL;
        }
        try {
            return valueOf(value.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw DueException.invalid("Tipo de BL inválido: " + value);
        }
    }

    /** Termos de frete aceitos. */
    public static String freightLabel(String code) {
        if (code == null) {
            return "";
        }
        return switch (code) {
            case "PREPAID" -> "Pré-pago";
            case "COLLECT" -> "A cobrar";
            default -> code;
        };
    }
}
