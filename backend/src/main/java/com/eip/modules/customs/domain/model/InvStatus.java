package com.eip.modules.customs.domain.model;

/** Status da Commercial Invoice (docs/invoice-contract.md, secao 1). */
public enum InvStatus {
    RASCUNHO("Rascunho"),
    GERADA("Gerada"),
    EDITADA("Editada"),
    VALIDADA("Validada"),
    APROVADA("Aprovada"),
    ENVIADA("Enviada"),
    UTILIZADA("Utilizada"),
    ARQUIVADA("Arquivada");

    private final String label;

    InvStatus(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    public static InvStatus parse(String value) {
        if (value == null || value.isBlank()) {
            throw DueException.invalid("Status obrigatório.");
        }
        try {
            return valueOf(value.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw DueException.invalid("Status inválido: " + value);
        }
    }

    /** ENVIADA, UTILIZADA e ARQUIVADA nao aceitam edicao. */
    public boolean editable() {
        return this != ENVIADA && this != UTILIZADA && this != ARQUIVADA;
    }

    /** Status resultante de uma edicao: VALIDADA/APROVADA/GERADA voltam para EDITADA. */
    public InvStatus afterEdit() {
        return this == VALIDADA || this == APROVADA || this == GERADA ? EDITADA : this;
    }

    /**
     * RASCUNHO/GERADA/EDITADA -> VALIDADA (a ausencia de falha CRITICAL e checada pelo servico),
     * VALIDADA -> APROVADA -> ENVIADA -> UTILIZADA; qualquer status (exceto ARQUIVADA) -> ARQUIVADA.
     */
    public static boolean canTransition(InvStatus from, InvStatus to) {
        if (from == ARQUIVADA) {
            return false;
        }
        if (to == ARQUIVADA) {
            return true;
        }
        return switch (from) {
            case RASCUNHO, GERADA, EDITADA -> to == VALIDADA;
            case VALIDADA -> to == APROVADA;
            case APROVADA -> to == ENVIADA;
            case ENVIADA -> to == UTILIZADA;
            default -> false;
        };
    }
}
