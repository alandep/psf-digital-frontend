package com.eip.modules.logistics.adapter.in.bff.dto.porto;

import java.time.LocalDate;
import java.util.List;

/** Shipment row of the port "Embarques" tab. Vocabulary of shipmentStatus/trackingStatus: docs/embarques-contract.md. */
public record PortoEmbarque(
        String id,
        String portId,
        String shipmentNumber,
        String bookingNumber,
        List<String> containerNumbers,
        String vesselName,
        LocalDate etd,
        LocalDate eta,
        LocalDate ata,
        String shipmentStatus,
        String trackingStatus,
        List<PortoDocumento> documentos) {
}
