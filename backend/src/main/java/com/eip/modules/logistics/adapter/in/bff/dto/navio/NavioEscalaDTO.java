package com.eip.modules.logistics.adapter.in.bff.dto.navio;

import java.time.LocalDate;

/** Linha do Histórico de Escalas (role: ORIGEM, TRANSBORDO ou DESTINO; arrivalKind: ATA ou ETA). */
public record NavioEscalaDTO(
        String shipmentId,
        String shipmentNumber,
        String portName,
        String countryName,
        String role,
        LocalDate arrivalDate,
        String arrivalKind,
        LocalDate departureDate) {
}