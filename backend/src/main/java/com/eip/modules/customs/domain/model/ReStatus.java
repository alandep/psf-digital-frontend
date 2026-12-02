package com.eip.modules.customs.domain.model;

import java.util.Optional;

/** Status do RE legado (contrato docs/re-contract.md, secao B). */
public enum ReStatus {
    IMPORTADO("Importado"),
    VALIDADO("Validado"),
    DIVERGENTE("Divergente"),
    PENDENTE("Pendente"),
    CONVERTIDO("Convertido em DU-E"),
    ARQUIVADO("Arquivado");

    private final String label;

    ReStatus(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    /** RE convertido ou arquivado nao aceita edicao nem nova validacao. */
    public boolean locked() {
        return this == CONVERTIDO || this == ARQUIVADO;
    }

    public static Optional<ReStatus> parse(String value) {
        if (value == null || value.isBlank()) {
            return Optional.empty();
        }
        try {
            return Optional.of(valueOf(value.trim().toUpperCase()));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }
}
