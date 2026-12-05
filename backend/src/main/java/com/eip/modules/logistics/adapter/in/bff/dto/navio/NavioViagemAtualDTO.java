package com.eip.modules.logistics.adapter.in.bff.dto.navio;

import java.time.LocalDate;

/** Aba Viagem Atual: dados lidos do embarque da Viagem_Atual. */
public record NavioViagemAtualDTO(
        String voyageNumber,
        String originPortName,
        String destinationPortName,
        LocalDate eta,
        LocalDate etaOriginal,
        LocalDate etd,
        String shipmentId,
        String shipmentNumber) {
}