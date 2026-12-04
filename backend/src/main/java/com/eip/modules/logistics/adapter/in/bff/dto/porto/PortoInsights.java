package com.eip.modules.logistics.adapter.in.bff.dto.porto;

import com.eip.modules.logistics.api.Indicador;
import java.time.Instant;
import java.util.List;

/**
 * "IA & Insights" tab. Score, alerts and ranking are deterministic and always present.
 * {@code executiveSummary} is null when the AI is unavailable or the quota is exhausted
 * ({@code aiNotice} carries the message).
 */
public record PortoInsights(
        String portId,
        Indicador<Integer> logisticsScore,
        List<PortoAlerta> alerts,
        List<PortoRankingItem> portRanking,
        String executiveSummary,
        String aiNotice,
        String model,
        Instant generatedAt,
        boolean cached) {
}
