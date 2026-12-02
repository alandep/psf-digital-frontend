package com.eip.modules.customs.domain.model;

/** Status do Bill of Lading (docs/bill-of-lading-contract.md, secao 1). */
public enum BlStatus {
    DRAFT("Rascunho"),
    ISSUED("Emitido"),
    SURRENDERED("Surrendered"),
    RELEASED("Liberado");

    private final String label;

    BlStatus(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    public static BlStatus parse(String value) {
        if (value == null || value.isBlank()) {
            throw DueException.invalid("Status obrigatório.");
        }
        try {
            return valueOf(value.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw DueException.invalid("Status inválido: " + value);
        }
    }

    /** Somente DRAFT e ISSUED aceitam edicao. */
    public boolean editable() {
        return this == DRAFT || this == ISSUED;
    }

    /**
     * DRAFT -> ISSUED; ISSUED -> SURRENDERED (apenas OBL e TBL) ou RELEASED; SURRENDERED -> RELEASED. Os campos
     * obrigatorios para emitir sao checados pelo servico.
     */
    public static boolean canTransition(BlStatus from, BlStatus to, BlType type) {
        return switch (from) {
            case DRAFT -> to == ISSUED;
            case ISSUED -> to == RELEASED || (to == SURRENDERED && type != BlType.SWB);
            case SURRENDERED -> to == RELEASED;
            case RELEASED -> false;
        };
    }
}
