package com.eip.modules.integration.domain.port.out;

import java.util.Optional;
import java.util.UUID;

import com.eip.modules.integration.domain.model.CheckResult;
import com.eip.modules.integration.domain.model.IntegrationProvider;

/** Historico de resultados de teste por organizacao. */
public interface CheckResultPort {

    void save(UUID organizationId, CheckResult result);

    Optional<CheckResult> latest(UUID organizationId, IntegrationProvider provider);
}