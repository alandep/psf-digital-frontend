package com.eip.modules.logistics.domain.port.out;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Outbound port: read-only queries of the transport simulation (docs/transportadoras-contract.md,
 * sections 3 and 4). Every method is scoped to the tenant.
 */
public interface TransportadoraSimulacaoPort {

    /**
     * Delivered shipment (ENTREGUE) of an ACTIVE carrier on a route and modal, with the carrier
     * name and status.
     */
    record EntregaRotaLinha(
            UUID transportadoraId,
            String transportadoraNome,
            String transportadoraStatus,
            LocalDate etd,
            LocalDate eta,
            LocalDate ata,
            BigDecimal quantity,
            String unit,
            BigDecimal freightCost,
            String currency) {
    }

    /** True when the port belongs to the Tenant. */
    boolean portoDoTenant(UUID org, UUID portoId);

    /** True when the product (commodity registry) belongs to the Tenant. */
    boolean produtoDoTenant(UUID org, UUID produtoId);

    /**
     * ENTREGUE shipments of the Tenant with the same origin port, destination port and modal
     * ({@code modal} already upper-case, vocabulary of the contract), linked to ACTIVE carriers.
     */
    List<EntregaRotaLinha> entregasDaRota(UUID org, UUID origem, UUID destino, String modal);
}
