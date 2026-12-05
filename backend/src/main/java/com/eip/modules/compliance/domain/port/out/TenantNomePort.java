package com.eip.modules.compliance.domain.port.out;

import java.util.UUID;

/** Outbound port: nome do Tenant para os relatorios. */
public interface TenantNomePort {

    /** Nome do Tenant; vazio quando nao encontrado. */
    String nome(UUID organizationId);
}
