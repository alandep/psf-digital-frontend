package com.eip.modules.logistics.adapter.in.bff;

import java.time.LocalDate;
import java.util.UUID;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.eip.modules.logistics.application.EmbarqueQueryService.Filtro;
import com.eip.modules.logistics.application.EmbarqueRelatorioService;
import com.eip.modules.logistics.domain.model.LogisticsException;
import com.eip.modules.logistics.domain.model.ShipmentStatus;
import com.eip.modules.logistics.domain.model.TrackingStatus;

import lombok.RequiredArgsConstructor;

/** Exportacao CSV/PDF da lista de embarques (mesmos filtros da lista, sem paginacao). */
@RestController
@RequestMapping("/bff/logistica/embarques")
@RequiredArgsConstructor
public class EmbarqueRelatorioBffController {

    private static final MediaType CSV = new MediaType("text", "csv", java.nio.charset.StandardCharsets.UTF_8);

    private final EmbarqueRelatorioService relatorio;

    @GetMapping("/relatorio.csv")
    @PreAuthorize("@rbac.can('logistica/embarque','view')")
    public ResponseEntity<byte[]> csv(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String shipmentStatus,
            @RequestParam(required = false) String trackingStatus,
            @RequestParam(required = false) UUID exportador,
            @RequestParam(required = false) UUID commodity,
            @RequestParam(required = false) UUID portoOrigem,
            @RequestParam(required = false) UUID portoDestino,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dataInicio,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dataFim) {
        Filtro f = filtro(status, shipmentStatus, trackingStatus, exportador, commodity, portoOrigem, portoDestino,
                dataInicio, dataFim);
        return download(relatorio.csv(f), CSV, "embarques.csv");
    }

    @GetMapping("/relatorio.pdf")
    @PreAuthorize("@rbac.can('logistica/embarque','view')")
    public ResponseEntity<byte[]> pdf(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String shipmentStatus,
            @RequestParam(required = false) String trackingStatus,
            @RequestParam(required = false) UUID exportador,
            @RequestParam(required = false) UUID commodity,
            @RequestParam(required = false) UUID portoOrigem,
            @RequestParam(required = false) UUID portoDestino,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dataInicio,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dataFim) {
        Filtro f = filtro(status, shipmentStatus, trackingStatus, exportador, commodity, portoOrigem, portoDestino,
                dataInicio, dataFim);
        return download(relatorio.pdf(f), MediaType.APPLICATION_PDF, "embarques.pdf");
    }

    private static ResponseEntity<byte[]> download(byte[] body, MediaType type, String filename) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(filename).build().toString())
                .contentType(type)
                .body(body);
    }

    private static Filtro filtro(String status, String shipmentStatus, String trackingStatus, UUID exportador,
            UUID commodity, UUID portoOrigem, UUID portoDestino, LocalDate dataInicio, LocalDate dataFim) {
        return new Filtro(parseShipmentStatus(shipmentStatus != null ? shipmentStatus : status),
                parseTrackingStatus(trackingStatus), exportador, commodity, portoOrigem, portoDestino, dataInicio,
                dataFim);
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
}
