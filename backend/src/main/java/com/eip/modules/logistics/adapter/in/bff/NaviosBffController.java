package com.eip.modules.logistics.adapter.in.bff;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.eip.modules.logistics.adapter.in.bff.dto.navio.NavioContainerVinculadoDTO;
import com.eip.modules.logistics.adapter.in.bff.dto.navio.NavioDetalheDTO;
import com.eip.modules.logistics.adapter.in.bff.dto.navio.NavioEmbarqueVinculadoDTO;
import com.eip.modules.logistics.adapter.in.bff.dto.navio.NavioEntradaDTO;
import com.eip.modules.logistics.adapter.in.bff.dto.navio.NavioEscalaDTO;
import com.eip.modules.logistics.adapter.in.bff.dto.navio.NavioEspecificacoesDTO;
import com.eip.modules.logistics.adapter.in.bff.dto.navio.NavioIaDTO;
import com.eip.modules.logistics.adapter.in.bff.dto.navio.NavioKpisDTO;
import com.eip.modules.logistics.adapter.in.bff.dto.navio.NavioPaginaDTO;
import com.eip.modules.logistics.adapter.in.bff.dto.navio.NavioResumoDTO;
import com.eip.modules.logistics.adapter.in.bff.dto.navio.NavioViagemAtualDTO;
import com.eip.modules.logistics.api.MotorIndicadoresService.KpisNavios;
import com.eip.modules.logistics.application.NavioApplicationService;
import com.eip.modules.logistics.application.NavioApplicationService.Detalhe;
import com.eip.modules.logistics.application.NavioApplicationService.EmbarqueVinculado;
import com.eip.modules.logistics.application.NavioApplicationService.Escala;
import com.eip.modules.logistics.application.NavioApplicationService.Filtro;
import com.eip.modules.logistics.application.NavioApplicationService.NavioAvaliado;
import com.eip.modules.logistics.application.NavioApplicationService.Pagina;
import com.eip.modules.logistics.application.NavioCadastroService;
import com.eip.modules.logistics.application.NavioCadastroService.Comando;
import com.eip.modules.logistics.application.NavioInsightsService;
import com.eip.modules.logistics.application.NavioInsightsService.Resultado;
import com.eip.modules.logistics.domain.model.LogisticsException;
import com.eip.modules.logistics.domain.model.NavioStatus;
import com.eip.modules.logistics.domain.model.NavioTipo;
import com.eip.modules.logistics.domain.port.in.RegistrosLogisticosUseCase;
import com.eip.modules.logistics.domain.port.in.RegistrosLogisticosUseCase.NavioView;
import com.eip.modules.logistics.domain.port.out.NavioPort.NavioLinha;

import lombok.RequiredArgsConstructor;

/**
 * BFF da tela Navios (docs/navios-contract.md). {@code GET /opcoes} mantem o formato antigo de
 * {@code GET /bff/logistica/navios} (combo de navios de embarque e BL).
 */
@RestController
@RequestMapping("/bff/logistica/navios")
@RequiredArgsConstructor
public class NaviosBffController {

    private final NavioApplicationService service;
    private final NavioCadastroService cadastro;
    private final NavioInsightsService insights;
    private final RegistrosLogisticosUseCase registros;

    @GetMapping
    @PreAuthorize("@rbac.can('logistica/navios','view')")
    public NavioPaginaDTO listar(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String tipo,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String bandeira,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        Pagina p = service.listar(filtro(q, tipo, status, bandeira), page, size);
        return new NavioPaginaDTO(p.itens().stream().map(NaviosBffController::resumo).toList(), p.page(), p.size(),
                p.total());
    }

    @GetMapping("/kpis")
    @PreAuthorize("@rbac.can('logistica/navios','view')")
    public NavioKpisDTO kpis(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String tipo,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String bandeira) {
        KpisNavios k = service.kpis(filtro(q, tipo, status, bandeira));
        return new NavioKpisDTO(k.totalRastreados(), k.emTransito(), k.noPorto(), k.semViagem(), k.comAlertaAtraso());
    }

    /** Combo de navios (antigo {@code GET /bff/logistica/navios}). */
    @GetMapping("/opcoes")
    @PreAuthorize("@rbac.can('logistica/navios','view') or @rbac.can('logistica/embarque','view')")
    public List<NavioView> opcoes() {
        return registros.navios();
    }

    @GetMapping("/{id}")
    @PreAuthorize("@rbac.can('logistica/navios','view')")
    public NavioDetalheDTO detalhe(@PathVariable UUID id) {
        return detalheDto(service.detalhe(id), insights.salvo(id).map(NaviosBffController::ia).orElse(null));
    }

    @GetMapping("/{id}/escalas")
    @PreAuthorize("@rbac.can('logistica/navios','view')")
    public List<NavioEscalaDTO> escalas(@PathVariable UUID id, @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        return service.escalas(id, page, size).stream().map(NaviosBffController::escala).toList();
    }

    @GetMapping("/{id}/embarques")
    @PreAuthorize("@rbac.can('logistica/navios','view')")
    public List<NavioEmbarqueVinculadoDTO> embarques(@PathVariable UUID id) {
        return service.embarquesVinculados(id).stream().map(NaviosBffController::embarque).toList();
    }

    @GetMapping("/{id}/ia")
    @PreAuthorize("@rbac.can('logistica/navios','view')")
    public NavioIaDTO ia(@PathVariable UUID id) {
        return ia(insights.gerar(id));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("@rbac.can('logistica/navios','create')")
    public NavioDetalheDTO criar(@RequestBody NavioEntradaDTO req) {
        UUID id = cadastro.criar(comando(req));
        return detalheDto(service.detalhe(id), null);
    }

    @PutMapping("/{id}")
    @PreAuthorize("@rbac.can('logistica/navios','edit')")
    public NavioDetalheDTO editar(@PathVariable UUID id, @RequestBody NavioEntradaDTO req) {
        cadastro.editar(id, comando(req));
        return detalheDto(service.detalhe(id), insights.salvo(id).map(NaviosBffController::ia).orElse(null));
    }

    // ------------------------------------------------------------------ mapeamento

    static Filtro filtro(String q, String tipo, String status, String bandeira) {
        return new Filtro(q, enumDe(NavioTipo.class, "tipo", tipo), enumDe(NavioStatus.class, "status", status),
                bandeira);
    }

    private static <E extends Enum<E>> E enumDe(Class<E> tipo, String campo, String v) {
        if (v == null || v.isBlank()) {
            return null;
        }
        try {
            return Enum.valueOf(tipo, v.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw LogisticsException.unprocessable("VALIDATION_ERROR", campo, campo + " inválido");
        }
    }

    static Comando comando(NavioEntradaDTO r) {
        return new Comando(r.name(), r.imoNumber(), r.flagCode(), r.vesselType(), r.capacity(), r.capacityUnit(),
                r.operatorId(), r.voyageNumber(), r.version(), r.owner(), r.yearBuilt(), r.length(), r.beam(),
                r.draft(), r.grossTonnage(), r.deadweight());
    }

    static NavioResumoDTO resumo(NavioAvaliado a) {
        NavioLinha n = a.navio();
        return new NavioResumoDTO(n.id().toString(), n.name(), n.imo(), n.flagCode(), n.flagName(), n.tipo(),
                n.capacidade(), n.unidade(), n.operadorId() == null ? null : n.operadorId().toString(),
                n.operadorNome(), a.localizacao(), a.eta(), NavioStatus.valueOf(a.status().name()), a.atrasado(),
                a.diasAtraso(), a.embarquesVinculados(), n.version());
    }

    static NavioDetalheDTO detalheDto(Detalhe d, NavioIaDTO ia) {
        NavioAvaliado a = d.avaliado();
        NavioLinha n = a.navio();
        NavioViagemAtualDTO viagem = null;
        if (d.viagem() != null) {
            var v = d.viagem();
            viagem = new NavioViagemAtualDTO(n.numeroViagem(), v.portoOrigemNome(), v.portoDestinoNome(), v.eta(),
                    d.etaOriginal(), v.etd(), v.id().toString(), v.shipmentNumber());
        }
        return new NavioDetalheDTO(n.id().toString(), n.name(), n.imo(), n.flagCode(), n.flagName(), n.tipo(),
                n.capacidade(), n.unidade(), n.operadorId() == null ? null : n.operadorId().toString(),
                n.operadorNome(), a.localizacao(), a.eta(), NavioStatus.valueOf(a.status().name()), a.atrasado(),
                a.diasAtraso(), a.embarquesVinculados(), n.version(),
                new NavioEspecificacoesDTO(n.proprietario(), n.operadorNome(), n.anoConstrucao(), n.comprimento(),
                        n.boca(), n.calado(), n.arqueacaoBruta(), n.porteBruto(), n.capacidade(), n.unidade()),
                viagem, d.semDados(), ia);
    }

    static NavioEscalaDTO escala(Escala e) {
        var x = e.escala();
        return new NavioEscalaDTO(x.embarqueId(), x.shipmentNumber(), x.porto(), e.pais(), x.tipo().name(),
                x.arrivalDate(), x.arrivalKind(), x.departureDate());
    }

    static NavioEmbarqueVinculadoDTO embarque(EmbarqueVinculado v) {
        var l = v.linha();
        return new NavioEmbarqueVinculadoDTO(l.id().toString(), l.shipmentNumber(),
                l.status() == null ? null : l.status().wireValue(), l.exporterName(), l.importerName(),
                l.portoOrigemNome(), l.portoDestinoNome(), l.etd(), l.eta(), v.diasAtraso(),
                v.quantidadeContainers(),
                v.containers().stream().map(c -> new NavioContainerVinculadoDTO(c.id().toString(), c.numero(),
                        c.tamanho(), c.status())).toList());
    }

    static NavioIaDTO ia(Resultado r) {
        return new NavioIaDTO(r.texto(), r.modelo(), r.geradoEm(), r.cache(), r.aviso());
    }
}
