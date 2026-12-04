package com.eip.modules.logistics.adapter.in.bff;

import java.util.UUID;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.eip.modules.logistics.adapter.in.bff.dto.porto.PortoAlerta;
import com.eip.modules.logistics.adapter.in.bff.dto.porto.PortoInsights;
import com.eip.modules.logistics.adapter.in.bff.dto.porto.PortoRankingItem;
import com.eip.modules.logistics.application.PortoInsightsService;
import com.eip.modules.logistics.application.PortoInsightsService.Insights;

import lombok.RequiredArgsConstructor;

/** IA & Insights do porto (docs/portos-contract.md, secao 3): GET e POST de {@code /{id}/insights}. */
@RestController
@RequestMapping("/bff/logistica/portos")
@RequiredArgsConstructor
public class PortoInsightsBffController {

    private final PortoInsightsService service;

    @GetMapping("/{id}/insights")
    @PreAuthorize("@rbac.can('logistica/portos','view')")
    public PortoInsights consultar(@PathVariable UUID id) {
        return dto(service.consultar(id));
    }

    @PostMapping("/{id}/insights")
    @PreAuthorize("@rbac.can('logistica/portos','view')")
    public PortoInsights gerar(@PathVariable UUID id) {
        return dto(service.gerar(id));
    }

    static PortoInsights dto(Insights i) {
        return new PortoInsights(
                i.portId().toString(), i.logisticsScore(),
                i.alerts().stream().map(a -> new PortoAlerta(a.severity(), a.message(), a.detectedAt())).toList(),
                i.portRanking().stream()
                        .map(r -> new PortoRankingItem(r.position(), r.portId().toString(), r.portName(),
                                r.logisticsScore(), r.congestionLevel()))
                        .toList(),
                i.executiveSummary(), i.aiNotice(), i.model(), i.generatedAt(), i.cached());
    }
}
