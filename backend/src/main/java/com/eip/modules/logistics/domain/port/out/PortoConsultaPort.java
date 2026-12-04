package com.eip.modules.logistics.domain.port.out;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.eip.modules.logistics.domain.model.ShipmentStatus;

/**
 * Outbound port: read-only queries of the ports screen (registry rows and the Tenant shipments
 * that pass through a port). Every method is scoped to the tenant.
 */
public interface PortoConsultaPort {

    /**
     * Port registry row. {@code name}, {@code unLocode} and {@code country} come from
     * porto_referencia when the port references one, otherwise from the legacy columns.
     * {@code modalsCount} and {@code customsServicesCount} are the sizes of the array columns.
     */
    record PortoLinha(
            UUID id,
            String portoReferenciaId,
            String name,
            String unLocode,
            String country,
            String city,
            BigDecimal latitude,
            BigDecimal longitude,
            String portType,
            String operator,
            Long annualCapacity,
            String operationalStatus,
            String operatingHours,
            Integer berthCount,
            BigDecimal maxDraft,
            Long storageCapacity,
            Integer containerYardCapacity,
            Integer dailyThroughput,
            int modalsCount,
            int customsServicesCount,
            Instant updatedAt) {
    }

    /** Shipment of the Tenant linked to at least one port (origin, destination or transshipment). */
    record EmbarquePortoLinha(
            UUID id,
            UUID portoOrigemId,
            UUID portoDestinoId,
            UUID transshipmentPortId,
            ShipmentStatus status,
            LocalDate eta,
            LocalDate ata) {
    }

    /**
     * Registry row plus the infrastructure fields not in {@link PortoLinha}. {@code version} is the
     * optimistic-lock version of the registry row (0 while the table has no version column).
     */
    record PortoCadastro(
            PortoLinha linha,
            Integer silosCount,
            Integer warehousesCount,
            List<String> equipment,
            List<String> supportedModals,
            List<String> customsServices,
            long version) {
    }

    /** Shipment of the Tenant that passes through the port, with the data of the detail tabs. */
    record EmbarqueDoPortoLinha(
            UUID id,
            String shipmentNumber,
            String bookingNumber,
            String vesselName,
            List<String> containerNumbers,
            UUID portoOrigemId,
            String portoOrigemNome,
            UUID portoDestinoId,
            String portoDestinoNome,
            UUID transshipmentPortId,
            UUID transportadoraId,
            ShipmentStatus status,
            LocalDate etd,
            LocalDate eta,
            LocalDate ata,
            BigDecimal freightCost,
            BigDecimal insuranceCost,
            BigDecimal portCharges,
            String currency,
            UUID dueId,
            UUID reId,
            UUID invoiceId,
            UUID packingListId,
            UUID billOfLadingId,
            UUID certificateId) {
    }

    List<PortoLinha> portos(UUID org);

    /** Registry of one port of the Tenant; empty when the id does not exist in the Tenant. */
    Optional<PortoCadastro> cadastro(UUID org, UUID portoId);

    /** Shipments of the Tenant whose origin, destination or transshipment port is {@code portoId}. */
    List<EmbarqueDoPortoLinha> embarquesDoPorto(UUID org, UUID portoId);

    List<EmbarquePortoLinha> embarquesComPorto(UUID org);
}
