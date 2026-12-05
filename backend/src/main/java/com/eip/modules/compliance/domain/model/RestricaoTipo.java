package com.eip.modules.compliance.domain.model;

/** Tipo de restricao regulatoria. {@code EMBARGO} e {@code PROIBICAO} bloqueiam exportacoes (F12). */
public enum RestricaoTipo {
    EMBARGO,
    PROIBICAO,
    RESTRICAO_SANITARIA,
    RESTRICAO_FITOSSANITARIA,
    SANCAO,
    OUTRA
}
