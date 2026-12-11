package com.eip.modules.bi.domain.model;

import java.util.Arrays;
import java.util.Optional;

/**
 * Parametros que uma metrica pode aceitar. A {@link #chave()} e o nome da propriedade em
 * {@code Widget.parametros} no Contrato_DTO (camelCase).
 */
public enum ParametroMetrica {
    PERIODO_INICIO("periodoInicio"),
    PERIODO_FIM("periodoFim"),
    PAIS("pais"),
    PRODUTO_ID("produtoId"),
    CLIENTE_ID("clienteId");

    private final String chave;

    ParametroMetrica(String chave) {
        this.chave = chave;
    }

    public String chave() {
        return chave;
    }

    public static Optional<ParametroMetrica> porChave(String chave) {
        return Arrays.stream(values()).filter(p -> p.chave.equals(chave)).findFirst();
    }
}
