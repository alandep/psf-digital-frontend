package com.eip.modules.logistics.adapter.in.bff;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.eip.modules.logistics.adapter.in.bff.dto.transportadora.RotaFrequente;
import com.eip.modules.logistics.adapter.in.bff.dto.transportadora.TransportadoraAlerta;
import com.eip.modules.logistics.adapter.in.bff.dto.transportadora.TransportadoraCadastrais;
import com.eip.modules.logistics.adapter.in.bff.dto.transportadora.TransportadoraDesempenho;
import com.eip.modules.logistics.adapter.in.bff.dto.transportadora.TransportadoraDetalhe;
import com.eip.modules.logistics.adapter.in.bff.dto.transportadora.TransportadoraEmbarqueLigado;
import com.eip.modules.logistics.adapter.in.bff.dto.transportadora.TransportadoraInsights;
import com.eip.modules.logistics.adapter.in.bff.dto.transportadora.TransportadoraKpis;
import com.eip.modules.logistics.adapter.in.bff.dto.transportadora.TransportadoraLista;
import com.eip.modules.logistics.adapter.in.bff.dto.transportadora.TransportadoraListaItem;
import com.eip.modules.logistics.adapter.in.bff.dto.transportadora.TransportadoraOpcao;
import com.eip.modules.logistics.adapter.in.bff.dto.transportadora.TransportadoraServicosCobertura;
import com.eip.modules.logistics.application.TransportadoraApplicationService;
import com.eip.modules.logistics.application.TransportadoraApplicationService.Cobertura;
import com.eip.modules.logistics.application.TransportadoraApplicationService.Desempenho;
import com.eip.modules.logistics.application.TransportadoraApplicationService.Detalhe;
import com.eip.modules.logistics.application.TransportadoraApplicationService.EmbarqueLigado;
import com.eip.modules.logistics.application.TransportadoraApplicationService.Filtro;
import com.eip.modules.logistics.application.TransportadoraApplicationService.Kpis;
import com.eip.modules.logistics.application.TransportadoraApplicationService.Pagina;
import com.eip.modules.logistics.application.TransportadoraApplicationService.TransportadoraAvaliada;
import com.eip.modules.logistics.domain.port.out.TransportadoraConsultaPort.CadastroLinha;
import com.eip.modules.logistics.domain.port.out.TransportadoraConsultaPort.EmbarqueLigadoLinha;
import com.eip.modules.logistics.domain.port.out.TransportadoraConsultaPort.TransportadoraLinha;

import lombok.RequiredArgsConstructor;

/**
 * BFF da tela Transportadoras (docs/transportadoras-contract.md, secao 4). {@code GET /opcoes}
 * alimenta os combos de embarque e BL e usa a permissao de embarque.
 */
@RestController
@RequestMapping("/bff/logistica/transportadoras")
@RequiredArgsConstructor
public class TransportadorasBffController {

    private final TransportadoraApplicationService service;

    @GetMapping
    @PreAuthorize("@rbac.can('logistica/transportadoras','view')")
    public TransportadoraLista listar(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String modalPrincipal,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String state,
            @RequestParam(required = false) Integer minScore,
            @RequestParam(required = false) BigDecimal maxCostPerTon,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        Pagina p = service.listar(new Filtro(q, modalPrincipal, status, state, minScore, maxCostPerTon),
                page, size);
        return new TransportadoraLista(p.itens().stream().map(TransportadorasBffController::item).toList(),
                p.page(), p.size(), p.total());
    }

    @GetMapping("/kpis")
    @PreAuthorize("@rbac.can('logistica/transportadoras','view')")
    public TransportadoraKpis kpis(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String modalPrincipal,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String state,
            @RequestParam(required = false) Integer minScore,
            @RequestParam(required = false) BigDecimal maxCostPerTon) {
        Kpis k = service.kpis(new Filtro(q, modalPrincipal, status, state, minScore, maxCostPerTon));
        return new TransportadoraKpis(k.totalTransportadoras(), k.ativas(), k.transportadorasComEntregas(),
                k.scoreMedio(), k.slaMedio(), k.custoMedioPorTonelada());
    }

    @GetMapping("/opcoes")
    @PreAuthorize("@rbac.can('logistica/embarque','view')")
    public List<TransportadoraOpcao> opcoes(
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "false") boolean somenteAtivas) {
        return service.opcoes(q, somenteAtivas).stream()
                .map(o -> new TransportadoraOpcao(o.id().toString(), o.nome(), o.cnpj(), o.status()))
                .toList();
    }

    private static TransportadoraListaItem item(TransportadoraAvaliada a) {
        TransportadoraLinha t = a.linha();
        return new TransportadoraListaItem(
                t.id().toString(), t.razaoSocial(), t.nomeFantasia(), t.cnpj(), t.modalPrincipal(),
                t.country(), t.state(), t.city(), t.status(),
                a.score(), a.sla(), a.custoPorTonelada(), a.totalEntregas());
    }

    @GetMapping("/{id}")
    @PreAuthorize("@rbac.can('logistica/transportadoras','view')")
    public TransportadoraDetalhe detalhe(@PathVariable UUID id) {
        return detalhe(service.detalhe(id));
    }

    static TransportadoraDetalhe detalhe(Detalhe d) {
        return new TransportadoraDetalhe(
                cadastrais(d.cadastro()), cobertura(d.cobertura()), desempenho(d.desempenho()),
                d.embarques().stream().map(TransportadorasBffController::embarque).toList(),
                d.totalEmbarques(),
                new TransportadoraInsights(d.score(), d.alertas().stream()
                        .map(a -> new TransportadoraAlerta(a.severidade(), a.codigo(), a.mensagem())).toList(),
                        null));
    }

    private static TransportadoraCadastrais cadastrais(CadastroLinha c) {
        return new TransportadoraCadastrais(
                c.id().toString(), c.razaoSocial(), c.nomeFantasia(), c.cnpj(), c.modalPrincipal(),
                c.country(), c.state(), c.city(), c.address(), c.contactName(), c.phone(), c.email(),
                c.website(), c.status(), c.createdAt(), c.updatedAt(), c.version());
    }

    private static TransportadoraServicosCobertura cobertura(Cobertura c) {
        return new TransportadoraServicosCobertura(c.modalPrincipal(), c.modais(), c.portos(), c.paises(),
                c.rotas().stream().map(r -> new RotaFrequente(r.origem(), r.destino(), r.shipmentCount(),
                        r.tempoMedioDias(), r.custoMedioFrete())).toList(),
                c.amostraEmbarques());
    }

    private static TransportadoraDesempenho desempenho(Desempenho d) {
        return new TransportadoraDesempenho(d.score(), d.pontualidade(), d.sla(), d.tempoMedioEntregaDias(),
                d.custoPorTonelada(), d.totalEntregas());
    }

    private static TransportadoraEmbarqueLigado embarque(EmbarqueLigado e) {
        EmbarqueLigadoLinha l = e.linha();
        return new TransportadoraEmbarqueLigado(
                l.id().toString(), l.shipmentNumber(), l.portoOrigemNome(), l.portoDestinoNome(), l.modal(),
                l.quantity(), l.unit(), l.etd(), l.eta(), l.ata(), e.diasAtraso(), l.status().name(),
                e.tracking().label());
    }
}