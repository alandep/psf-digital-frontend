package com.eip.modules.logistics.domain.port.out;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * Outbound port (read-only) of the "IA &amp; Automacao" tab: delivered shipments of the tenant on a
 * route (origin + destination port). Scoped to the tenant.
 */
public interface EmbarqueIaConsultaPort {

    /**
     * Delivered shipment (ENTREGUE) of the route.
     *
     * @param custoTotalBrl freight + insurance + port charges when the currency is BRL (or absent);
     *                      null for other currencies or when no cost is informed
     * @param tempoDias     days from ETD to ATA; null when either date is unknown
     * @param diasAtraso    days from ETA to ATA, never negative (0 when unknown)
     * @param noPrazo       true when ATA &lt;= ETA (both known)
     * @param considerada   true when ETA and ATA are both known (counts for the SLA)
     */
    record EntregueRota(
            UUID id,
            UUID portoOrigemId,
            UUID portoDestinoId,
            String portoDestinoNome,
            String rotaId,
            UUID transportadoraId,
            String transportadoraNome,
            BigDecimal custoTotalBrl,
            Integer tempoDias,
            int diasAtraso,
            boolean noPrazo,
            boolean considerada,
            BigDecimal quantidade,
            String unidade) {
    }

    /** Delivered shipments of the tenant with the given origin and destination ports. */
    List<EntregueRota> entreguesDaRota(UUID org, UUID portoOrigemId, UUID portoDestinoId);
}
