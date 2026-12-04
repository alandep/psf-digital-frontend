package com.eip.modules.logistics.adapter.in.bff;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.eip.modules.logistics.adapter.in.bff.dto.porto.PortoDadosGerais;
import com.eip.modules.logistics.adapter.in.bff.dto.porto.PortoDetalhe;
import com.eip.modules.logistics.adapter.in.bff.dto.porto.PortoDocumento;
import com.eip.modules.logistics.adapter.in.bff.dto.porto.PortoEmbarque;
import com.eip.modules.logistics.adapter.in.bff.dto.porto.PortoEmbarques;
import com.eip.modules.logistics.adapter.in.bff.dto.porto.PortoIndicadoresOperacionais;
import com.eip.modules.logistics.adapter.in.bff.dto.porto.PortoInfraestrutura;
import com.eip.modules.logistics.adapter.in.bff.dto.porto.PortoRotaLogistica;
import com.eip.modules.logistics.adapter.in.bff.dto.porto.PortoKpis;
import com.eip.modules.logistics.adapter.in.bff.dto.porto.PortoLista;
import com.eip.modules.logistics.adapter.in.bff.dto.porto.PortoListaItem;
import com.eip.modules.logistics.application.PortoApplicationService;
import com.eip.modules.logistics.application.PortoApplicationService.Filtro;
import com.eip.modules.logistics.application.PortoApplicationService.EmbarqueDoPorto;
import com.eip.modules.logistics.application.PortoApplicationService.EmbarquesPorto;
import com.eip.modules.logistics.application.PortoApplicationService.Indicadores;
import com.eip.modules.logistics.application.PortoApplicationService.Kpis;
import com.eip.modules.logistics.application.PortoApplicationService.Pagina;
import com.eip.modules.logistics.application.PortoApplicationService.PortoAvaliado;
import com.eip.modules.logistics.domain.model.LogisticsContract.CongestionLevel;
import com.eip.modules.logistics.domain.model.LogisticsException;
import com.eip.modules.logistics.domain.port.in.RegistrosLogisticosUseCase;
import com.eip.modules.logistics.domain.port.in.RegistrosLogisticosUseCase.PortoView;
import com.eip.modules.logistics.domain.port.out.PortoConsultaPort.EmbarqueDoPortoLinha;
import com.eip.modules.logistics.domain.port.out.PortoConsultaPort.PortoCadastro;
import com.eip.modules.logistics.domain.port.out.PortoConsultaPort.PortoLinha;

import lombok.RequiredArgsConstructor;

/**
 * BFF da tela Portos & Terminais (docs/portos-contract.md, secao 3). {@code GET /opcoes} mantem o
 * formato antigo de {@code GET /bff/logistica/portos} (combo de portos de embarque e BL).
 */
@RestController
@RequestMapping("/bff/logistica/portos")
@RequiredArgsConstructor
public class PortosBffController {

    private final PortoApplicationService service;
    private final RegistrosLogisticosUseCase registros;

    @GetMapping
    @PreAuthorize("@rbac.can('logistica/portos','view')")
    public PortoLista listar(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String country,
            @RequestParam(required = false) String portType,
            @RequestParam(required = false) String operationalStatus,
            @RequestParam(required = false) String congestionLevel,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        Pagina p = service.listar(filtro(q, country, portType, operationalStatus, congestionLevel), page, size);
        return new PortoLista(p.itens().stream().map(PortosBffController::item).toList(),
                p.total(), p.page(), p.size());
    }

    @GetMapping("/kpis")
    @PreAuthorize("@rbac.can('logistica/portos','view')")
    public PortoKpis kpis(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String country,
            @RequestParam(required = false) String portType,
            @RequestParam(required = false) String operationalStatus,
            @RequestParam(required = false) String congestionLevel) {
        Kpis k = service.kpis(filtro(q, country, portType, operationalStatus, congestionLevel));
        return new PortoKpis(k.totalPortos(), k.portosOperacionais(), k.portosCongestionados(),
                k.scoreLogisticoMedio(), k.embarquesAtivos());
    }

    @GetMapping("/{id}")
    @PreAuthorize("@rbac.can('logistica/portos','view')")
    public PortoDetalhe detalhe(@PathVariable UUID id) {
        PortoCadastro c = service.detalhe(id);
        PortoLinha p = c.linha();
        return new PortoDetalhe(
                new PortoDadosGerais(p.id().toString(), p.portoReferenciaId(), p.name(), p.unLocode(),
                        p.country(), p.city(), p.latitude(), p.longitude(), p.portType(), p.operator(),
                        p.annualCapacity(), p.operationalStatus(), p.operatingHours(), p.updatedAt(),
                        c.version()),
                new PortoInfraestrutura(p.berthCount(), p.maxDraft(), p.storageCapacity(), c.silosCount(),
                        c.warehousesCount(), p.containerYardCapacity(), c.equipment(), p.dailyThroughput(),
                        c.supportedModals(), c.customsServices()));
    }

    @GetMapping("/{id}/indicadores")
    @PreAuthorize("@rbac.can('logistica/portos','view')")
    public PortoIndicadoresOperacionais indicadores(@PathVariable UUID id) {
        Indicadores i = service.indicadores(id);
        return new PortoIndicadoresOperacionais(i.portId().toString(), i.avgWaitTime(), i.avgBerthingTime(),
                i.avgClearanceTime(), i.currentOccupancy(), i.congestionLevel(), i.dailyMovement(),
                i.sampleSize(), i.lastUpdated());
    }

    @GetMapping("/{id}/rotas")
    @PreAuthorize("@rbac.can('logistica/portos','view')")
    public List<PortoRotaLogistica> rotas(@PathVariable UUID id) {
        return service.rotas(id).stream()
                .map(r -> new PortoRotaLogistica(r.id().toString(), r.portId().toString(), r.origin(),
                        r.destination(), r.shipmentCount(), r.avgTime(), r.avgCost()))
                .toList();
    }

    @GetMapping("/{id}/embarques")
    @PreAuthorize("@rbac.can('logistica/portos','view')")
    public PortoEmbarques embarques(@PathVariable UUID id) {
        EmbarquesPorto e = service.embarques(id);
        String portId = id.toString();
        return new PortoEmbarques(
                e.ativos().stream().map(x -> embarque(portId, x)).toList(),
                e.entreguesRecentes().stream().map(x -> embarque(portId, x)).toList());
    }

    private static PortoEmbarque embarque(String portId, EmbarqueDoPorto x) {
        EmbarqueDoPortoLinha l = x.linha();
        return new PortoEmbarque(l.id().toString(), portId, l.shipmentNumber(), l.bookingNumber(),
                l.containerNumbers(), l.vesselName(), l.etd(), l.eta(), l.ata(), l.status().wireValue(),
                x.tracking().label(),
                x.documentos().stream().map(d -> new PortoDocumento(d.kind(), d.number(), d.status())).toList());
    }

    /** Combo de portos (antigo {@code GET /bff/logistica/portos}). */
    @GetMapping("/opcoes")
    @PreAuthorize("@rbac.can('logistica/embarque','view')")
    public List<PortoView> opcoes() {
        return registros.portos();
    }

    private static Filtro filtro(String q, String country, String portType, String operationalStatus,
                                 String congestionLevel) {
        return new Filtro(q, country, portType, operationalStatus, parseCongestion(congestionLevel));
    }

    private static CongestionLevel parseCongestion(String v) {
        if (v == null || v.isBlank()) {
            return null;
        }
        try {
            return CongestionLevel.valueOf(v.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw LogisticsException.unprocessable("VALIDATION_ERROR", "congestionLevel",
                    "congestionLevel inválido: use LOW, MEDIUM, HIGH ou CRITICAL");
        }
    }

    private static PortoListaItem item(PortoAvaliado a) {
        PortoLinha p = a.linha();
        return new PortoListaItem(
                p.id().toString(), p.name(), p.unLocode(), p.country(), p.city(), p.portType(),
                p.operator(), p.annualCapacity(), p.operationalStatus(),
                a.logisticsScore(), a.congestionLevel(), p.updatedAt());
    }
}
