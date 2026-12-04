package com.eip.modules.integration.api;

import java.util.UUID;

import com.eip.modules.integration.api.DueLookupApi.LookupException;
import com.eip.modules.integration.api.DueLookupApi.LookupResult;

/** Consulta (somente leitura) de um LPCO (MAPA/Vigiagro) no Portal Unico Siscomex. */
public interface LpcoLookupApi {

    /**
     * @throws LookupException quando a consulta falha (credencial ausente, recusa do orgao, indisponibilidade...)
     */
    LookupResult lpco(UUID org, UUID user, String ip, String numero);
}
