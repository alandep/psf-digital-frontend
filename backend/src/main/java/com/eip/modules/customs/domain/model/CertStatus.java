package com.eip.modules.customs.domain.model;

import java.time.LocalDate;

/** Status do certificado. VENCIDO e derivado na leitura (sem job). */
public enum CertStatus {
    SOLICITADO("Solicitado"),
    PENDENTE("Pendente"),
    EMITIDO("Emitido"),
    VALIDO("Válido"),
    VINCULADO("Vinculado"),
    VENCIDO("Vencido"),
    ARQUIVADO("Arquivado");

    private final String label;

    CertStatus(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    public static CertStatus parse(String value) {
        if (value == null || value.isBlank()) {
            throw DueException.invalid("Status obrigatório.");
        }
        try {
            return valueOf(value.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw DueException.invalid("Status inválido: " + value);
        }
    }

    /** Status que passam a VENCIDO quando a validade ja passou. */
    public boolean expirable() {
        return this == EMITIDO || this == VALIDO || this == VINCULADO;
    }

    public static CertStatus effective(CertStatus stored, LocalDate expiry, LocalDate today) {
        if (stored.expirable() && expiry != null && expiry.isBefore(today)) {
            return VENCIDO;
        }
        return stored;
    }

    /**
     * Fluxo SOLICITADO -> PENDENTE -> EMITIDO -> VALIDO -> VINCULADO; qualquer status (exceto ARQUIVADO) pode ir
     * para ARQUIVADO. VENCIDO nunca e gravado.
     */
    public static boolean canTransition(CertStatus from, CertStatus to) {
        if (from == ARQUIVADO || to == VENCIDO || from == VENCIDO) {
            return false;
        }
        if (to == ARQUIVADO) {
            return true;
        }
        return switch (from) {
            case SOLICITADO -> to == PENDENTE;
            case PENDENTE -> to == EMITIDO;
            case EMITIDO -> to == VALIDO;
            case VALIDO -> to == VINCULADO;
            default -> false;
        };
    }
}
