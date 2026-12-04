package com.eip.modules.logistics.domain.port.out;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Outbound port: read-only data of the export simulation (docs/portos-contract.md, section 5).
 * Every Tenant-scoped method receives the organization id.
 */
public interface PortoSimulacaoPort {

    /** Row of the global porto_referencia table. */
    record ReferenciaPorto(String codigo, String nome) {
    }

    /**
     * Delivered shipment of the Tenant on the simulated origin and destination. {@code portoId} and
     * {@code portoNome} identify the port that handled the cargo (transshipment port when present,
     * otherwise the origin port); {@code rotaDescricao} is the free route text of the shipment.
     */
    record EmbarqueEntregueRota(
            UUID id,
            UUID portoId,
            String portoNome,
            String rotaDescricao,
            LocalDate etd,
            LocalDate eta,
            LocalDate ata,
            BigDecimal freightCost,
            BigDecimal insuranceCost,
            BigDecimal portCharges,
            String currency) {
    }

    /** Reference port by UN/LOCODE; empty when the code is not in the reference registry. */
    Optional<ReferenciaPorto> referenciaPorto(String codigo);

    /** True when the product id exists in the product registry of the Tenant. */
    boolean produtoExiste(UUID org, UUID produtoId);

    /** ENTREGUE shipments of the Tenant whose origin and destination ports reference the given codes. */
    List<EmbarqueEntregueRota> entreguesDaRota(UUID org, String origemCodigo, String destinoCodigo);
}
