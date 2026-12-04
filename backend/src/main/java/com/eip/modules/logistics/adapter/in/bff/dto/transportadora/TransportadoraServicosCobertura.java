package com.eip.modules.logistics.adapter.in.bff.dto.transportadora;

import java.util.List;

/**
 * "Serviços e cobertura" tab. Everything is derived from the carrier registration and from
 * the Tenant's shipments linked to it; there is no free-text fleet, capacity or certification.
 *
 * @param modalPrincipal registered main modal
 * @param modaisOperados distinct modals of the linked shipments
 * @param portos distinct port names (origin, destination, transshipment) of the linked shipments
 * @param paises distinct countries of those ports
 * @param rotasFrequentes routes ordered by shipmentCount desc, then origin and destination asc (max 10)
 * @param amostraEmbarques number of linked shipments the coverage is based on
 */
public record TransportadoraServicosCobertura(
        String modalPrincipal,
        List<String> modaisOperados,
        List<String> portos,
        List<String> paises,
        List<RotaFrequente> rotasFrequentes,
        int amostraEmbarques) {
}
