package com.eip.modules.logistics.adapter.in.bff;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.eip.modules.logistics.adapter.in.bff.dto.porto.PortoSimulacaoAlternativa;
import com.eip.modules.logistics.adapter.in.bff.dto.porto.PortoSimulacaoRequest;
import com.eip.modules.logistics.adapter.in.bff.dto.porto.PortoSimulacaoResposta;
import com.eip.modules.logistics.adapter.in.bff.dto.porto.PortoSimulacaoResultado;
import com.eip.modules.logistics.api.Indicador;
import com.eip.modules.logistics.application.PortoSimulacaoService;
import com.eip.modules.logistics.application.PortoSimulacaoService.Comando;
import com.eip.modules.logistics.application.PortoSimulacaoService.Resultado;
import com.eip.modules.logistics.application.PortoSimulacaoService.Simulacao;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** Simulacao de exportacao (docs/portos-contract.md, secao 5): {@code POST /bff/logistica/portos/simulacao}. */
@RestController
@RequestMapping("/bff/logistica/portos")
@RequiredArgsConstructor
public class PortoSimulacaoBffController {

    private final PortoSimulacaoService service;

    @PostMapping("/simulacao")
    @PreAuthorize("@rbac.can('logistica/portos','view')")
    public PortoSimulacaoResposta simular(@Valid @RequestBody PortoSimulacaoRequest r) {
        Simulacao s = service.simular(new Comando(
                r.product(), r.quantity(), r.origin(), r.destination(), r.incoterm(), r.date()));
        return new PortoSimulacaoResposta(resultado(s.resultado()), s.explanation(), s.aiNotice());
    }

    static Indicador<PortoSimulacaoResultado> resultado(Indicador<Resultado> i) {
        if (i.semDados()) {
            return Indicador.semDados(i.motivo());
        }
        Resultado r = i.valor();
        return Indicador.de(new PortoSimulacaoResultado(
                r.bestPort(), r.bestRoute(), r.estimatedCost(), r.estimatedTime(), r.eta(), r.delayRate(),
                r.sampleSize(),
                r.alternatives().stream()
                        .map(a -> new PortoSimulacaoAlternativa(a.position(), a.portId(), a.port(), a.routeId(),
                                a.route(), a.cost(), a.time(), a.delayRate(), a.sampleSize()))
                        .toList()));
    }
}
