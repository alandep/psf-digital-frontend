package com.eip.modules.compliance.domain.port.out;

/** Outbound port: leitura somente por GET de uma Fonte_Oficial_Configurada de lista de sancoes. */
public interface FonteSancoesPort {

    /** @return o conteudo bruto; 422 para URL invalida/indisponivel, 413 acima de {@code maxBytes}. */
    byte[] baixar(String url, long maxBytes);
}
