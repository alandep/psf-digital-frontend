package com.eip.modules.conhecimento.application;

import java.util.List;

import com.eip.modules.conhecimento.domain.ConhecimentoPort.Artigo;

/** Acesso de teste a busca da Central de Conhecimento. */
public final class ConhecimentoTestAccess {
    private ConhecimentoTestAccess() {
    }

    public static List<String> termos(String q) {
        return ConhecimentoService.termos(q);
    }

    public static int relevancia(Artigo a, List<String> termos) {
        return ConhecimentoService.relevancia(a, termos);
    }
}
