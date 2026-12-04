package com.eip.modules.logistics.adapter.in.bff;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.eip.modules.logistics.adapter.in.bff.dto.embarque.EmbarqueDTO;
import com.eip.modules.logistics.adapter.in.bff.dto.embarque.EmbarqueInput;
import com.eip.modules.logistics.adapter.in.bff.dto.embarque.EmbarqueListaDTO;
import com.eip.modules.logistics.adapter.in.bff.dto.embarque.OpcaoReferenciaDTO;
import com.eip.modules.logistics.application.EmbarqueApplicationService;
import com.eip.modules.logistics.application.EmbarqueQueryService;
import com.eip.modules.logistics.application.EmbarqueQueryService.Filtro;
import com.eip.modules.logistics.domain.model.LogisticsException;
import com.eip.modules.logistics.domain.model.ShipmentStatus;
import com.eip.modules.logistics.domain.model.TrackingStatus;
import com.eip.modules.logistics.domain.port.in.GerenciarEmbarquesUseCase;
import com.eip.modules.logistics.domain.port.in.GerenciarEmbarquesUseCase.EmbarquesDashboard;
import com.eip.modules.logistics.domain.port.in.GerenciarEmbarquesUseCase.EmbarqueView;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/**
 * BFF endpoints backing the shipment (embarque) management screens.
 */
@RestController
@RequestMapping("/bff/logistica/embarques")
@RequiredArgsConstructor
public class EmbarqueBffController {

    private final GerenciarEmbarquesUseCase useCase;
    private final EmbarqueQueryService queryService;
    private final EmbarqueApplicationService embarqueService;

    /**
     * Lista paginada com resumo e alertas do conjunto filtrado. {@code status} segue aceito
     * como alias legado de {@code shipmentStatus}.
     */
    @GetMapping
    @PreAuthorize("@rbac.can('logistica/embarque','view')")
    public EmbarqueListaDTO listar(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String shipmentStatus,
            @RequestParam(required = false) String trackingStatus,
            @RequestParam(required = false) UUID exportador,
            @RequestParam(required = false) UUID commodity,
            @RequestParam(required = false) UUID portoOrigem,
            @RequestParam(required = false) UUID portoDestino,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dataInicio,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dataFim,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        Filtro filtro = new Filtro(
                parseShipmentStatus(shipmentStatus != null ? shipmentStatus : status),
                parseTrackingStatus(trackingStatus),
                exportador, commodity, portoOrigem, portoDestino, dataInicio, dataFim);
        return EmbarqueListaMapper.toDto(queryService.listar(filtro, page, size));
    }

    @GetMapping("/opcoes/exportadores")
    @PreAuthorize("@rbac.can('logistica/embarque','view')")
    public List<OpcaoReferenciaDTO> opcoesExportadores() {
        return queryService.exportadores().stream().map(EmbarqueListaMapper::toDto).toList();
    }

    @GetMapping("/opcoes/importadores")
    @PreAuthorize("@rbac.can('logistica/embarque','view')")
    public List<OpcaoReferenciaDTO> opcoesImportadores() {
        return queryService.importadores().stream().map(EmbarqueListaMapper::toDto).toList();
    }

    @GetMapping("/opcoes/commodities")
    @PreAuthorize("@rbac.can('logistica/embarque','view')")
    public List<OpcaoReferenciaDTO> opcoesCommodities() {
        return queryService.commodities().stream().map(EmbarqueListaMapper::toDto).toList();
    }

    @GetMapping("/opcoes/portos")
    @PreAuthorize("@rbac.can('logistica/embarque','view')")
    public List<OpcaoReferenciaDTO> opcoesPortos() {
        return queryService.portos().stream().map(EmbarqueListaMapper::toDto).toList();
    }

    @GetMapping("/opcoes/navios")
    @PreAuthorize("@rbac.can('logistica/embarque','view')")
    public List<OpcaoReferenciaDTO> opcoesNavios() {
        return queryService.navios().stream().map(EmbarqueListaMapper::toDto).toList();
    }

    @GetMapping("/opcoes/transportadoras")
    @PreAuthorize("@rbac.can('logistica/embarque','view')")
    public List<OpcaoReferenciaDTO> opcoesTransportadoras() {
        return queryService.transportadoras().stream().map(EmbarqueListaMapper::toDto).toList();
    }

    @GetMapping("/opcoes/contratos")
    @PreAuthorize("@rbac.can('logistica/embarque','view')")
    public List<OpcaoReferenciaDTO> opcoesContratos() {
        return queryService.contratos().stream().map(EmbarqueListaMapper::toDto).toList();
    }

    private static ShipmentStatus parseShipmentStatus(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return ShipmentStatus.valueOf(value.trim());
        } catch (IllegalArgumentException ex) {
            throw LogisticsException.unprocessable("VALIDATION_ERROR", "shipmentStatus",
                    "Status de embarque inválido");
        }
    }

    private static TrackingStatus parseTrackingStatus(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return TrackingStatus.fromLabel(value.trim());
        } catch (IllegalArgumentException ex) {
            throw LogisticsException.unprocessable("VALIDATION_ERROR", "trackingStatus",
                    "Status de tracking inválido");
        }
    }

    @GetMapping("/dashboard")
    @PreAuthorize("@rbac.can('logistica/embarque','view')")
    public EmbarquesDashboard dashboard() {
        return useCase.dashboard();
    }

    @GetMapping("/{id}")
    @PreAuthorize("@rbac.can('logistica/embarque','view')")
    public EmbarqueDTO porId(@PathVariable UUID id) {
        return EmbarqueListaMapper.toDto(embarqueService.obter(id));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("@rbac.can('logistica/embarque','create')")
    public EmbarqueDTO criar(@Valid @RequestBody EmbarqueInput input) {
        return EmbarqueListaMapper.toDto(embarqueService.criar(EmbarqueInputMapper.toComando(input)));
    }

    @PutMapping("/{id}")
    @PreAuthorize("@rbac.can('logistica/embarque','edit')")
    public EmbarqueDTO atualizar(@PathVariable UUID id, @Valid @RequestBody EmbarqueInput input) {
        return EmbarqueListaMapper.toDto(embarqueService.atualizar(id, EmbarqueInputMapper.toComando(input)));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("@rbac.can('logistica/embarque','delete')")
    public void excluir(@PathVariable UUID id) {
        embarqueService.excluir(id);
    }

    @PostMapping("/{id}/transito")
    @PreAuthorize("@rbac.can('logistica/embarque','edit')")
    public EmbarqueView iniciarTransito(@PathVariable UUID id) {
        return useCase.iniciarTransito(id);
    }

    @PostMapping("/{id}/concluir")
    @PreAuthorize("@rbac.can('logistica/embarque','edit')")
    public EmbarqueView concluir(@PathVariable UUID id) {
        return useCase.concluir(id);
    }

    @PostMapping("/{id}/cancelar")
    @PreAuthorize("@rbac.can('logistica/embarque','edit')")
    public EmbarqueView cancelar(@PathVariable UUID id) {
        return useCase.cancelar(id);
    }
}
