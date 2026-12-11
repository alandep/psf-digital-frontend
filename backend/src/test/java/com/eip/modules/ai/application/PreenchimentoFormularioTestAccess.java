package com.eip.modules.ai.application;

import java.util.List;
import java.util.Map;

import com.eip.modules.ai.domain.port.in.PreencherFormularioUseCase.Campo;

/** Acesso de teste as regras estaticas de {@link PreenchimentoFormularioService}. */
public final class PreenchimentoFormularioTestAccess {
    private PreenchimentoFormularioTestAccess() {
    }

    public static Map<String, String> local(String texto, List<Campo> campos) {
        return PreenchimentoFormularioService.local(texto, campos);
    }

    public static String dinheiro(String texto) {
        return PreenchimentoFormularioService.dinheiro(texto);
    }

    public static String validar(Campo c, String v) {
        return PreenchimentoFormularioService.validar(c, v);
    }
}
