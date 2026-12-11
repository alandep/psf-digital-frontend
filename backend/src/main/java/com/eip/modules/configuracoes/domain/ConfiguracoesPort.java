package com.eip.modules.configuracoes.domain;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Persistencia das configuracoes do Tenant. */
public interface ConfiguracoesPort {

    record Valor(String valor, Instant alteradoEm, String alteradoPor) {
    }

    Map<String, Valor> valores(UUID org);

    void gravar(UUID org, String chave, String valor, UUID usuario);

    void remover(UUID org, String chave);

    List<String> modelosIa();
}
