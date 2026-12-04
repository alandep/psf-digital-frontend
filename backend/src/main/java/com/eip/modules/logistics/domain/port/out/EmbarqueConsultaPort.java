package com.eip.modules.logistics.domain.port.out;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.eip.modules.logistics.domain.model.ShipmentStatus;

/**
 * Outbound port: read-only queries of the shipment list (filters that do not depend on derived
 * values, enriched rows, historical delay rates and reference options). Every method is scoped
 * to the tenant.
 */
public interface EmbarqueConsultaPort {

    /** Filters resolved in the store (E logico). Null means "no filter". */
    record FiltroBase(
            ShipmentStatus shipmentStatus,
            UUID exportadorId,
            UUID commodityId,
            UUID portoOrigemId,
            UUID portoDestinoId,
            LocalDate etdInicio,
            LocalDate etdFim) {
    }

    /** Shipment row with the referenced names, ordered by updatedAt desc. */
    record EmbarqueLinha(
            UUID id,
            String shipmentNumber,
            UUID exportId,
            UUID exporterId,
            String exporterName,
            UUID importerId,
            String importerName,
            UUID commodityId,
            String commodity,
            BigDecimal quantity,
            String unit,
            String incoterm,
            String modal,
            UUID navioId,
            String navioNome,
            String navioImo,
            UUID transportadoraId,
            String shippingCompany,
            String bookingNumber,
            UUID billOfLadingId,
            String freightType,
            UUID portoOrigemId,
            String portoOrigemNome,
            UUID portoDestinoId,
            String portoDestinoNome,
            UUID transshipmentPortId,
            String routeDescription,
            LocalDate etd,
            LocalDate eta,
            LocalDate ata,
            String trackingUrl,
            ShipmentStatus status,
            UUID dueId,
            UUID reId,
            UUID invoiceId,
            UUID packingListId,
            UUID certificateId,
            LocalDate certificadoValidade,
            BigDecimal freightCost,
            BigDecimal insuranceCost,
            BigDecimal portCharges,
            String currency,
            UUID createdBy,
            UUID updatedBy,
            OffsetDateTime createdAt,
            OffsetDateTime updatedAt,
            long version) {
    }

    /** Container of a shipment. */
    record ContainerLinha(
            UUID id,
            UUID embarqueId,
            String numero,
            String tipo,
            String sealNumber,
            BigDecimal tara,
            BigDecimal grossWeight,
            BigDecimal netWeight,
            LocalDate stuffingDate) {
    }

    /** Reference option for a combo. */
    record Opcao(UUID id, String nome) {
    }

    /** Matching shipments, most recently updated first (id desc as tie-breaker). */
    List<EmbarqueLinha> buscar(UUID org, FiltroBase filtro);

    /** One shipment with the referenced names, or empty when absent from the tenant. */
    java.util.Optional<EmbarqueLinha> porId(UUID org, UUID id);

    /** Containers of the given shipments, grouped by shipment id. */
    Map<UUID, List<ContainerLinha>> containersDe(UUID org, Collection<UUID> embarqueIds);

    /** Share (0..1) of delivered shipments (with ATA) that arrived late, by carrier. */
    Map<UUID, Double> taxaAtrasoPorTransportadora(UUID org);

    /** Share (0..1) of delivered shipments (with ATA) that arrived late, by destination port. */
    Map<UUID, Double> taxaAtrasoPorPortoDestino(UUID org);

    List<Opcao> clientes(UUID org);

    List<Opcao> commodities(UUID org);

    List<Opcao> portos(UUID org);

    List<Opcao> navios(UUID org);

    List<Opcao> transportadoras(UUID org);

    /** export.id + export.reference of the tenant. */
    List<Opcao> contratos(UUID org);
}
