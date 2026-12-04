package com.eip.modules.logistics.adapter.in.bff;

import java.math.BigDecimal;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.eip.modules.logistics.application.TransportadoraApplicationService.Filtro;
import com.eip.modules.logistics.application.TransportadoraRelatorioService;

import lombok.RequiredArgsConstructor;

/** Exportacao PDF da lista de transportadoras (mesmos filtros da lista, sem paginacao). */
@RestController
@RequestMapping("/bff/logistica/transportadoras")
@RequiredArgsConstructor
public class TransportadoraRelatorioBffController {

    private final TransportadoraRelatorioService relatorio;

    @GetMapping("/relatorio.pdf")
    @PreAuthorize("@rbac.can('logistica/transportadoras','view')")
    public ResponseEntity<byte[]> pdf(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String modalPrincipal,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String state,
            @RequestParam(required = false) Integer minScore,
            @RequestParam(required = false) BigDecimal maxCostPerTon) {
        Filtro f = new Filtro(q, modalPrincipal, status, state, minScore, maxCostPerTon);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename("transportadoras.pdf").build().toString())
                .contentType(MediaType.APPLICATION_PDF)
                .body(relatorio.pdf(f));
    }
}
