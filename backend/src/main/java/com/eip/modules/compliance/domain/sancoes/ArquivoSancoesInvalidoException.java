package com.eip.modules.compliance.domain.sancoes;

/** Arquivo de lista de sancoes sem cabecalho valido no layout documentado (Requisito 10.2/10.8). */
public class ArquivoSancoesInvalidoException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public ArquivoSancoesInvalidoException(String message) {
        super(message);
    }
}
