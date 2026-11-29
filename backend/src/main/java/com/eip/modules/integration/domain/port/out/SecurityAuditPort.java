package com.eip.modules.integration.domain.port.out;

import java.util.UUID;

/** Trilha de auditoria (security_event). Nunca lanca excecao e nunca recebe segredo. */
public interface SecurityAuditPort {

    void record(UUID userId, UUID organizationId, String type, String ip);
}