package com.eip.modules.logistics.adapter.in.bff.dto.embarque;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import com.eip.modules.logistics.domain.model.ShipmentStatus;
import com.eip.modules.logistics.domain.model.TrackingStatus;

/**
 * Shipment output DTO. Field names are identical to the TypeScript {@code Embarque}
 * (src/types/embarque.ts); every referenced catalog entry carries id and name.
 */
public record EmbarqueDTO(
        String id,
        String shipmentNumber,
        String contractId,
        String exporterId,
        String exporterName,
        String importerId,
        String importerName,
        String commodityId,
        String commodity,
        BigDecimal quantity,
        String unit,
        String incoterm,
        String transportMode,
        String vesselId,
        String vesselName,
        String vesselImo,
        String shippingCompanyId,
        String shippingCompany,
        String bookingNumber,
        String billOfLadingId,
        String freightType,
        List<ContainerDTO> containers,
        Integer containerCount,
        String portOriginId,
        String portOriginName,
        String portDestinationId,
        String portDestinationName,
        String transshipmentPortId,
        String routeDescription,
        LocalDate etd,
        LocalDate eta,
        LocalDate ata,
        Integer delayDays,
        String trackingUrl,
        ShipmentStatus shipmentStatus,
        TrackingStatus trackingStatus,
        Integer delayRiskScore,
        DocumentacaoDTO documentacao,
        IaAutomacaoDTO iaAutomacao,
        FinanceiroDTO financeiro,
        AuditoriaDTO auditoria,
        Long version) {
}
