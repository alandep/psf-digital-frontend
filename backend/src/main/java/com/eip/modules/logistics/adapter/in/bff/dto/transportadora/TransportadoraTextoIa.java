package com.eip.modules.logistics.adapter.in.bff.dto.transportadora;

import java.time.Instant;
import java.util.List;

/**
 * "Gerado por IA" block, kept apart from the calculated indicators. When the AI is
 * unavailable or the Tenant quota is exhausted, {@code executiveSummary} is null,
 * {@code suggestions} is empty and {@code unavailableReason} explains why.
 */
public record TransportadoraTextoIa(
        String executiveSummary,
        List<TransportadoraSugestao> suggestions,
        String model,
        Instant generatedAt,
        boolean cached,
        String unavailableReason) {
}
