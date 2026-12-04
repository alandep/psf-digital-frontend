package com.eip.modules.logistics.adapter.in.bff;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.eip.modules.logistics.application.EmbarqueAuditoriaService;
import com.eip.modules.logistics.application.EmbarqueAuditoriaService.PaginaAuditoria;

import lombok.RequiredArgsConstructor;

/** Auditoria do embarque: historico paginado e exportacao CSV. */
@RestController
@RequestMapping("/bff/logistica/embarques")
@RequiredArgsConstructor
public class EmbarqueAuditoriaBffController {

    private static final MediaType CSV = new MediaType("text", "csv", java.nio.charset.StandardCharsets.UTF_8);

    private final EmbarqueAuditoriaService service;

    public record ItemDTO(String id, String userId, String userName, String action,
            Map<String, Object> changedFields, OffsetDateTime createdAt) {
    }

    public record PaginaDTO(List<ItemDTO> items, long total, int page, int size) {
    }

    @GetMapping("/{id}/auditoria")
    @PreAuthorize("@rbac.can('logistica/embarque','view')")
    public PaginaDTO listar(@PathVariable UUID id, @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        PaginaAuditoria p = service.listar(id, page, size);
        return new PaginaDTO(p.items().stream().map(i -> new ItemDTO(i.id().toString(),
                i.userId() == null ? null : i.userId().toString(), i.userName(), i.action(), i.changedFields(),
                i.createdAt())).toList(), p.total(), p.page(), p.size());
    }

    @GetMapping("/{id}/auditoria.csv")
    @PreAuthorize("@rbac.can('logistica/embarque','view')")
    public ResponseEntity<byte[]> csv(@PathVariable UUID id) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename("embarque-auditoria.csv").build().toString())
                .contentType(CSV)
                .body(service.csv(id));
    }
}
