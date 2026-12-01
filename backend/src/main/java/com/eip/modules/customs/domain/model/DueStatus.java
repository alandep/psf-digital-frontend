package com.eip.modules.customs.domain.model;

import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;

/** Status da DU-E (secao 2 do contrato). O codigo nao tem acento; o rotulo pt-BR vem daqui. */
public enum DueStatus {
    RASCUNHO("Rascunho"),
    VALIDACAO("Validação"),
    PRONTO_ENVIO("Pronto para envio"),
    ENVIADO("Enviado"),
    RECEBIDO("Recebido"),
    EM_ANALISE("Em análise"),
    LIBERADO("Liberado"),
    AVERBADO("Averbado"),
    CONCLUIDO("Concluído"),
    REJEITADO("Rejeitado");

    private final String label;

    DueStatus(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    /** Transicoes manuais permitidas: RASCUNHO<->VALIDACAO, VALIDACAO->PRONTO_ENVIO, PRONTO_ENVIO->ENVIADO. */
    public Set<DueStatus> manualTargets() {
        return switch (this) {
            case RASCUNHO -> EnumSet.of(VALIDACAO);
            case VALIDACAO -> EnumSet.of(RASCUNHO, PRONTO_ENVIO);
            case PRONTO_ENVIO -> EnumSet.of(ENVIADO);
            default -> EnumSet.noneOf(DueStatus.class);
        };
    }

    public boolean canMoveTo(DueStatus target) {
        return manualTargets().contains(target);
    }

    /** Somente rascunho e validacao permitem edicao dos dados. */
    public boolean editable() {
        return this == RASCUNHO || this == VALIDACAO;
    }

    public static Optional<DueStatus> parse(String raw) {
        if (raw == null) {
            return Optional.empty();
        }
        String norm = java.text.Normalizer.normalize(raw.trim(), java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "").toUpperCase(java.util.Locale.ROOT).replace(' ', '_');
        for (DueStatus s : values()) {
            if (s.name().equals(norm)) {
                return Optional.of(s);
            }
        }
        return Optional.empty();
    }
}
