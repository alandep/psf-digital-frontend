package com.eip.modules.logistics.adapter.in.bff;

import java.util.UUID;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.eip.modules.logistics.adapter.in.bff.dto.embarque.EmbarqueAlertaDTO;
import com.eip.modules.logistics.adapter.in.bff.dto.embarque.IaAutomacaoDTO;
import com.eip.modules.logistics.adapter.in.bff.dto.embarque.IaResumoDTO;
import com.eip.modules.logistics.application.EmbarqueIaResumoService;
import com.eip.modules.logistics.application.EmbarqueIaResumoService.Resultado;
import com.eip.modules.logistics.application.EmbarqueIaService;
import com.eip.modules.logistics.application.EmbarqueIaService.Previsao;

import lombok.RequiredArgsConstructor;

/** Aba IA &amp; Automacao do embarque: indicadores deterministicos e resumo executivo por IA. */
@RestController
@RequestMapping("/bff/logistica/embarques/{id}/ia")
@RequiredArgsConstructor
public class EmbarqueIaBffController {

    private final EmbarqueIaService service;
    private final EmbarqueIaResumoService resumoService;

    @GetMapping
    @PreAuthorize("@rbac.can('logistica/embarque','view')")
    public IaAutomacaoDTO obter(@PathVariable UUID id) {
        return toDto(service.obter(id));
    }

    @PostMapping("/resumo")
    @PreAuthorize("@rbac.can('logistica/embarque','edit')")
    public IaResumoDTO resumo(@PathVariable UUID id) {
        Resultado r = resumoService.resumir(id);
        return new IaResumoDTO(r.summary(), r.suggestions(), r.model(), r.generatedAt(), r.cached(), r.aiNotice(),
                r.painel().previsao().delayRiskScore(), r.painel().delayDays(), r.painel().trackingStatus(),
                r.painel().alertas().stream()
                        .map(a -> new EmbarqueAlertaDTO(a.embarqueId().toString(), a.numero(), a.tipo(),
                                a.mensagem()))
                        .toList(),
                toDto(r.painel().previsao()));
    }

    static IaAutomacaoDTO toDto(Previsao p) {
        return new IaAutomacaoDTO(p.sugestaoRota(), p.portoSugeridoId(), p.portoSugerido(), p.etaPredito(),
                p.delayRiskScore(), p.economiaEstimada(), p.melhorTransportadoraId(), p.melhorTransportadora(),
                p.tamanhoAmostra(), p.semDados(), p.motivo());
    }
}
