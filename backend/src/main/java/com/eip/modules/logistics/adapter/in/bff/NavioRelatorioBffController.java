package com.eip.modules.logistics.adapter.in.bff;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.eip.modules.logistics.application.NavioApplicationService.Filtro;
import com.eip.modules.logistics.application.NavioRelatorioService;

import lombok.RequiredArgsConstructor;

/** Exportacao CSV/PDF da lista de navios (mesmos filtros da lista, sem paginacao); exige {@code export}. */
@RestController
@RequestMapping("/bff/logistica/navios")
@RequiredArgsConstructor
public class NavioRelatorioBffController {

    private static final MediaType CSV = new MediaType("text", "csv", java.nio.charset.StandardCharsets.UTF_8);

    private final NavioRelatorioService relatorio;

    @GetMapping("/relatorio.csv")
    @PreAuthorize("@rbac.can('logistica/navios','export')")
    public ResponseEntity<byte[]> csv(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String tipo,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String bandeira) {
        Filtro f = NaviosBffController.filtro(q, tipo, status, bandeira);
        return download(relatorio.csv(f), CSV, "navios.csv");
    }

    @GetMapping("/relatorio.pdf")
    @PreAuthorize("@rbac.can('logistica/navios','export')")
    public ResponseEntity<byte[]> pdf(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String tipo,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String bandeira) {
        Filtro f = NaviosBffController.filtro(q, tipo, status, bandeira);
        return download(relatorio.pdf(f), MediaType.APPLICATION_PDF, "navios.pdf");
    }

    private static ResponseEntity<byte[]> download(byte[] body, MediaType type, String filename) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(filename).build().toString())
                .contentType(type)
                .body(body);
    }
}
