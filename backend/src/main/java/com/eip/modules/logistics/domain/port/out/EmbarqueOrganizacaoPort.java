package com.eip.modules.logistics.domain.port.out;

import java.util.UUID;

/** Outbound port: tenant display data used in reports. */
public interface EmbarqueOrganizacaoPort {

    /** Name of the tenant, empty when not found. */
    String nome(UUID organizationId);
}
