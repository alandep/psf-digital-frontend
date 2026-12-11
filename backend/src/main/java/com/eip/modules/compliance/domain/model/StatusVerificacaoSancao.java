package com.eip.modules.compliance.domain.model;

/** Status de uma verificacao de sancao. */
public enum StatusVerificacaoSancao {
    MATCH_CONFIRMADO,
    MATCH_POTENCIAL,
    EM_ANALISE,
    FALSO_POSITIVO,
    SEM_MATCH
}
