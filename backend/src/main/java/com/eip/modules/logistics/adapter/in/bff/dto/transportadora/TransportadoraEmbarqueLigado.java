package com.eip.modules.logistics.adapter.in.bff.dto.transportadora;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Shipment linked to the carrier. Field names, status vocabulary and calculations
 * (delayDays, trackingStatus) are those of docs/embarques-contract.md.
 */
public record TransportadoraEmbarqueLigado(
        String id,
        String shipmentNumber,
        String portOriginName,
        String portDestinationName,
        String transportMode,
        BigDecimal quantity,
        String unit,
        LocalDate etd,
        LocalDate eta,
        LocalDate ata,
        int delayDays,
        String shipmentStatus,
        String trackingStatus) {
}
