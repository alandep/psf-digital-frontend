package com.eip.modules.logistics.application;

import com.eip.platform.error.DomainException;

/** Motivo apresentavel quando a IA nao responde; os indicadores calculados seguem completos. */
final class AiFalha {

    /** Codigo estavel do erro de franquia do modulo ai (evita dependencia de tipo nao exposto). */
    private static final String QUOTA_CODE = "AI_QUOTA_EXCEEDED";
    static final String FRANQUIA_ESGOTADA = "Franquia de IA esgotada";
    static final String INDISPONIVEL = "IA indisponível no momento";

    private AiFalha() {
    }

    static String motivo(RuntimeException e) {
        return e instanceof DomainException d && QUOTA_CODE.equals(d.getCode()) ? FRANQUIA_ESGOTADA : INDISPONIVEL;
    }
}
