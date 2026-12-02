package com.eip.modules.customs.domain.model;

/** Status da Packing List (docs/packing-list-contract.md, secao 1). */
public enum PackStatus {
    RASCUNHO("Rascunho"),
    PENDENTE_VALIDACAO("Pendente de validação"),
    VALIDADO("Validado"),
    APROVADO("Aprovado"),
    VINCULADO_EMBARQUE("Vinculado a embarque"),
    FINALIZADO("Finalizado");

    private final String label;

    PackStatus(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    public static PackStatus parse(String value) {
        if (value == null || value.isBlank()) {
            throw DueException.invalid("Status obrigatório.");
        }
        try {
            return valueOf(value.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw DueException.invalid("Status inválido: " + value);
        }
    }

    /** VINCULADO_EMBARQUE e FINALIZADO nao aceitam edicao. */
    public boolean editable() {
        return this != VINCULADO_EMBARQUE && this != FINALIZADO;
    }

    /** Editar VALIDADO/APROVADO volta a PENDENTE_VALIDACAO. */
    public PackStatus afterEdit() {
        return this == VALIDADO || this == APROVADO ? PENDENTE_VALIDACAO : this;
    }

    /**
     * RASCUNHO -> PENDENTE_VALIDACAO -> VALIDADO (sem falha CRITICAL, checada pelo servico) -> APROVADO ->
     * VINCULADO_EMBARQUE (exige embarque, checado pelo servico) -> FINALIZADO.
     */
    public static boolean canTransition(PackStatus from, PackStatus to) {
        return switch (from) {
            case RASCUNHO -> to == PENDENTE_VALIDACAO;
            case PENDENTE_VALIDACAO -> to == VALIDADO;
            case VALIDADO -> to == APROVADO;
            case APROVADO -> to == VINCULADO_EMBARQUE;
            case VINCULADO_EMBARQUE -> to == FINALIZADO;
            case FINALIZADO -> false;
        };
    }
}
