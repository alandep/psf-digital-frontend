package com.eip.modules.logistics.adapter.in.bff.dto.navio;

import java.time.LocalDate;
import java.util.List;

/** Embarque vinculado ao navio, com os mesmos valores da Tela_Embarques. */
public record NavioEmbarqueVinculadoDTO(
        String shipmentId,
        String shipmentNumber,
        String shipmentStatus,
        String exporterName,
        String importerName,
        String portOriginName,
        String portDestinationName,
        LocalDate etd,
        LocalDate eta,
        int delayDays,
        int containerCount,
        List<NavioContainerVinculadoDTO> containers) {
}