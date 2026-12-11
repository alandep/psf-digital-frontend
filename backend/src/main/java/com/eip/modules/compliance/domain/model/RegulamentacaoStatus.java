package com.eip.modules.compliance.domain.model;

/** Status de uma regulamentacao (vocabulario unico). EXPIRADA tambem e o resultado de statusEfetivo (Formula R1). */
public enum RegulamentacaoStatus {
    RASCUNHO,
    EM_REVISAO,
    ATIVA,
    SUSPENSA,
    REVOGADA,
    EXPIRADA,
    SUBSTITUIDA,
    ARQUIVADA
}
