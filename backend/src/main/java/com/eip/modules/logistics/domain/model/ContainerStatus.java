package com.eip.modules.logistics.domain.model;

/** Status do container na tela Containers (vocabulario unico; valor de fio = nome da constante). */
public enum ContainerStatus {
    RESERVADO,
    GATE_IN,
    CARREGADO,
    EM_TRANSITO,
    CHEGOU,
    GATE_OUT,
    DEVOLVIDO,
    RETIDO;

    /** Container_Ativo: qualquer status diferente de {@link #DEVOLVIDO} (Formula F5). */
    public boolean ativo() {
        return this != DEVOLVIDO;
    }
}
