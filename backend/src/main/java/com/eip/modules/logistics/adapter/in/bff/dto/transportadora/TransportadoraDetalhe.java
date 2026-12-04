package com.eip.modules.logistics.adapter.in.bff.dto.transportadora;

import java.util.List;

/**
 * Carrier detail, one block per tab. {@code embarquesLigados} holds the 50 most recent
 * shipments (updatedAt desc); {@code totalEmbarquesLigados} is the full count.
 * {@code iaInsights} carries only the calculated score and alerts here ({@code ia} is null
 * until the user asks for the AI text).
 */
public record TransportadoraDetalhe(
        TransportadoraCadastrais cadastrais,
        TransportadoraServicosCobertura servicosCobertura,
        TransportadoraDesempenho desempenho,
        List<TransportadoraEmbarqueLigado> embarquesLigados,
        int totalEmbarquesLigados,
        TransportadoraInsights iaInsights) {
}
