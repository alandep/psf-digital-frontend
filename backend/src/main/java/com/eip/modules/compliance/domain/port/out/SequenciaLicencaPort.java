package com.eip.modules.compliance.domain.port.out;

import java.util.UUID;

/** Outbound port: sequencia atomica do numero interno da licenca por Tenant e ano (V69). */
public interface SequenciaLicencaPort {

    /**
     * Incrementa atomicamente e devolve o proximo valor (1 na primeira chamada do Tenant no ano).
     * Chamadas concorrentes nunca recebem o mesmo valor.
     */
    long proximo(UUID organizationId, int ano);
}
