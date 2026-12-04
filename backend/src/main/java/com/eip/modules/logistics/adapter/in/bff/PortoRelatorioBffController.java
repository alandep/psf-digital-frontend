package com.eip.modules.logistics.adapter.in.bff;

import java.util.Locale;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.eip.modules.logistics.application.PortoApplicationService.Filtro;
import com.eip.modules.logistics.application.PortoRelatorioService;
import com.eip.modules.logistics.domain.model.LogisticsContract.CongestionLevel;
import com.eip.modules.logistics.domain.model.LogisticsException;

import lombok.RequiredArgsConstructor;

/** Exportacao PDF da lista de portos (mesmos filtros da lista, sem paginacao). */
@RestController
@RequestMapping("/bff/logistica/portos")
@RequiredArgsConstructor
public class PortoRelatorioBffController {

    private final PortoRelatorioService relatorio;

    @GetMapping("/relatorio.pdf")
    @PreAuthorize("@rbac.can('logistica/portos','view')")
    public ResponseEntity<byte[]> pdf(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String country,
            @RequestParam(required = false) String portType,
            @RequestParam(required = false) String operationalStatus,
            @RequestParam(required = false) String congestionLevel) {
        Filtro f = new Filtro(q, country, portType, operationalStatus, parseCongestion(congestionLevel));
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename("portos.pdf").build().toString())
                .contentType(MediaType.APPLICATION_PDF)
                .body(relatorio.pdf(f));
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
}
