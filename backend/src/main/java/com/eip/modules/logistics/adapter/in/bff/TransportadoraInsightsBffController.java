package com.eip.modules.logistics.adapter.in.bff;

import java.util.UUID;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.eip.modules.logistics.adapter.in.bff.dto.transportadora.TransportadoraAlerta;
import com.eip.modules.logistics.adapter.in.bff.dto.transportadora.TransportadoraInsights;
import com.eip.modules.logistics.adapter.in.bff.dto.transportadora.TransportadoraSugestao;
import com.eip.modules.logistics.adapter.in.bff.dto.transportadora.TransportadoraTextoIa;
import com.eip.modules.logistics.application.TransportadoraInsightsService;
import com.eip.modules.logistics.application.TransportadoraInsightsService.Insights;
import com.eip.modules.logistics.application.TransportadoraInsightsService.TextoIa;

import lombok.RequiredArgsConstructor;

/** BFF of the carrier "IA &amp; Insights" tab (docs/transportadoras-contract.md, section 4). */
@RestController
@RequestMapping("/bff/logistica/transportadoras")
@RequiredArgsConstructor
public class TransportadoraInsightsBffController {

    private final TransportadoraInsightsService service;

    @GetMapping("/{id}/ia/insights")
    @PreAuthorize("@rbac.can('logistica/transportadoras','view')")
    public TransportadoraInsights ultimo(@PathVariable UUID id) {
        return dto(service.ultimo(id));
    }

    @PostMapping("/{id}/ia/insights")
    @PreAuthorize("@rbac.can('logistica/transportadoras','view')")
    public TransportadoraInsights gerar(@PathVariable UUID id) {
        return dto(service.gerar(id));
    }

    static TransportadoraInsights dto(Insights i) {
        return new TransportadoraInsights(i.score(),
                i.alertas().stream().map(a -> new TransportadoraAlerta(a.severidade(), a.codigo(), a.mensagem()))
                        .toList(),
                i.ia() == null ? null : texto(i.ia()));
    }

    private static TransportadoraTextoIa texto(TextoIa t) {
        return new TransportadoraTextoIa(t.resumo(),
                t.sugestoes().stream().map(s -> new TransportadoraSugestao(s, null)).toList(),
                t.modelo(), t.geradoEm(), t.cache(), t.motivoIndisponivel());
    }
}
