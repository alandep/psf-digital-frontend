package com.eip.modules.compliance.domain.model;

/**
 * Lifecycle status of a license (vocabulario unico da tela Licencas). {@code VENCIDA} tambem e o
 * resultado do status efetivo (Formula F6) quando a validade ja passou.
 */
public enum LicencaStatus {
    ATIVA,
    PENDENTE,
    EM_RENOVACAO,
    SUSPENSA,
    VENCIDA,
    CANCELADA
}
