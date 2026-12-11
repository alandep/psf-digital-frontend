package com.eip.modules.automacao.domain;

/** Outbound port: POST JSON para um webhook HTTPS publico. */
public interface WebhookSaidaPort {

    /** @return o status HTTP; excecao para URL bloqueada ou falha de conexao. */
    int enviar(String url, String json);
}
