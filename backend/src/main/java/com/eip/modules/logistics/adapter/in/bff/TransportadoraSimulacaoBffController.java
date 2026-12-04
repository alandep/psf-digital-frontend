package com.eip.modules.logistics.adapter.in.bff;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.eip.modules.logistics.adapter.in.bff.dto.transportadora.TransportadoraRankingItem;
import com.eip.modules.logistics.adapter.in.bff.dto.transportadora.TransportadoraSimulacaoRequest;
import com.eip.modules.logistics.adapter.in.bff.dto.transportadora.TransportadoraSimulacaoResultado;
import com.eip.modules.logistics.api.Indicador;
import com.eip.modules.logistics.api.MotorIndicadoresService.ItemRanking;
import com.eip.modules.logistics.application.TransportadoraSimulacaoService;
import com.eip.modules.logistics.application.TransportadoraSimulacaoService.Pedido;
import com.eip.modules.logistics.application.TransportadoraSimulacaoService.Resultado;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** BFF of the transport simulation (docs/transportadoras-contract.md, section 4). */
@RestController
@RequestMapping("/bff/logistica/transportadoras")
@RequiredArgsConstructor
public class TransportadoraSimulacaoBffController {

    static final String MOTIVO_SEM_CUSTO = "Sem frete e quantidade em toneladas nos embarques entregues";

    private final TransportadoraSimulacaoService service;

    @PostMapping("/simulacao")
    @PreAuthorize("@rbac.can('logistica/transportadoras','view')")
    public TransportadoraSimulacaoResultado simular(@Valid @RequestBody TransportadoraSimulacaoRequest r) {
        Resultado res = service.simular(new Pedido(r.origin(), r.destination(), r.product(), r.quantity(),
                r.modal(), r.incoterm(), r.desiredDate()));
        return new TransportadoraSimulacaoResultado(res.semDados(), res.motivo(), res.bestCarrierId(),
                res.bestCarrier(), res.estimatedCost(), res.estimatedTime(), res.eta(), res.availability(),
                res.sampleSize(), res.ranking().stream().map(TransportadoraSimulacaoBffController::item).toList(),
                res.aiExplanation(), res.aiUnavailableReason());
    }

    private static TransportadoraRankingItem item(ItemRanking i) {
        return new TransportadoraRankingItem(i.posicao(), i.id(), i.nome(), i.sla(),
                i.custoPorTonelada() == null ? Indicador.semDados(MOTIVO_SEM_CUSTO) : Indicador.de(i.custoPorTonelada()),
                i.disponibilidade(), i.amostra());
    }
}
