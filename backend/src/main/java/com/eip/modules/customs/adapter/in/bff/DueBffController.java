package com.eip.modules.customs.adapter.in.bff;

import java.io.IOException;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.eip.modules.customs.application.DueEnrichmentService;
import com.eip.modules.customs.application.DueService;
import com.eip.modules.customs.application.DueViews.ApplySuggestionsCommand;
import com.eip.modules.customs.application.DueViews.DocumentUploadView;
import com.eip.modules.customs.application.DueViews.DownloadView;
import com.eip.modules.customs.application.DueViews.InsightView;
import com.eip.modules.customs.application.DueViews.SyncCommand;
import com.eip.modules.customs.application.DueViews.AttributeCommand;
import com.eip.modules.customs.application.DueViews.DueAttributeView;
import com.eip.modules.customs.application.DueViews.DueAuditView;
import com.eip.modules.customs.application.DueViews.DueCommand;
import com.eip.modules.customs.application.DueViews.DueDocumentView;
import com.eip.modules.customs.application.DueViews.DueMetricsView;
import com.eip.modules.customs.application.DueViews.DueOptionsView;
import com.eip.modules.customs.application.DueViews.DueProductView;
import com.eip.modules.customs.application.DueViews.DueTimelineView;
import com.eip.modules.customs.application.DueViews.DueValidationView;
import com.eip.modules.customs.application.DueViews.DueView;
import com.eip.modules.customs.application.DueViews.ItemCommand;
import com.eip.modules.customs.application.DueViews.StatusCommand;
import com.eip.modules.customs.domain.model.DueException;
import com.eip.modules.customs.domain.model.DueModel.Filter;
import com.eip.platform.tenant.OrganizationContext;
import com.eip.platform.tenant.OrganizationContextHolder;

import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;

/**
 * BFF da DU-E (contrato docs/due-contract.md, secao 5, etapa A). RBAC da tela {@code documentos/due}:
 * view para leitura, create/edit para escrita. Upload/OCR, IA e Siscomex ficam na etapa B.
 */
@RestController
@RequestMapping("/bff/due")
@RequiredArgsConstructor
public class DueBffController {

    private final DueService service;
    private final DueEnrichmentService enrichment;

    @GetMapping
    @PreAuthorize("@rbac.can('documentos/due','view')")
    public List<DueView> list(@RequestParam(required = false) String status,
            @RequestParam(required = false) String exportador, @RequestParam(required = false) String pais,
            @RequestParam(required = false) String produto, @RequestParam(required = false) String porto,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate inicio,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fim,
            @RequestParam(required = false) String q) {
        return service.list(org(), new Filter(status, exportador, pais, produto, porto, inicio, fim, q));
    }

    @GetMapping("/metricas")
    @PreAuthorize("@rbac.can('documentos/due','view')")
    public DueMetricsView metricas() {
        return service.metrics(org());
    }

    @GetMapping("/opcoes")
    @PreAuthorize("@rbac.can('documentos/due','view')")
    public DueOptionsView opcoes() {
        return service.options(org());
    }

    @GetMapping("/relatorio.pdf")
    @PreAuthorize("@rbac.can('documentos/due','view')")
    public ResponseEntity<byte[]> relatorio(@RequestParam(required = false) String status,
            @RequestParam(required = false) String exportador, @RequestParam(required = false) String pais,
            @RequestParam(required = false) String produto, @RequestParam(required = false) String porto,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate inicio,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fim,
            @RequestParam(required = false) String q) {
        byte[] body = service.reportPdf(org(),
                new Filter(status, exportador, pais, produto, porto, inicio, fim, q));
        return file(body, MediaType.APPLICATION_PDF, "relatorio-due.pdf");
    }

    @PostMapping
    @PreAuthorize("@rbac.can('documentos/due','create')")
    public DueView criar(@RequestBody(required = false) DueCommand body, HttpServletRequest request) {
        OrganizationContext c = ctx();
        DueCommand cmd = body != null ? body
                : new DueCommand(null, null, null, null, null, null, null, null, null, null, null, null, null);
        return service.create(org(c), c.userId(), request.getRemoteAddr(), cmd);
    }

    @PostMapping("/da-exportacao/{exportId}")
    @PreAuthorize("@rbac.can('documentos/due','create')")
    public DueView daExportacao(@PathVariable UUID exportId, HttpServletRequest request) {
        OrganizationContext c = ctx();
        return service.createFromExport(org(c), c.userId(), request.getRemoteAddr(), exportId);
    }

    @GetMapping("/{id}")
    @PreAuthorize("@rbac.can('documentos/due','view')")
    public DueView detalhe(@PathVariable UUID id) {
        return service.get(org(), id);
    }

    @PutMapping("/{id}")
    @PreAuthorize("@rbac.can('documentos/due','edit')")
    public DueView atualizar(@PathVariable UUID id, @RequestBody DueCommand body, HttpServletRequest request) {
        OrganizationContext c = ctx();
        return service.update(org(c), c.userId(), request.getRemoteAddr(), id, body);
    }

    @GetMapping("/{id}/itens")
    @PreAuthorize("@rbac.can('documentos/due','view')")
    public List<DueProductView> itens(@PathVariable UUID id) {
        return service.items(org(), id);
    }

    @PutMapping("/{id}/itens")
    @PreAuthorize("@rbac.can('documentos/due','edit')")
    public List<DueProductView> substituirItens(@PathVariable UUID id, @RequestBody List<ItemCommand> body,
            HttpServletRequest request) {
        OrganizationContext c = ctx();
        return service.replaceItems(org(c), c.userId(), request.getRemoteAddr(), id, body);
    }

    @GetMapping("/{id}/atributos")
    @PreAuthorize("@rbac.can('documentos/due','view')")
    public List<DueAttributeView> atributos(@PathVariable UUID id) {
        return service.attributes(org(), id);
    }

    @PutMapping("/{id}/atributos")
    @PreAuthorize("@rbac.can('documentos/due','edit')")
    public List<DueAttributeView> salvarAtributos(@PathVariable UUID id, @RequestBody List<AttributeCommand> body,
            HttpServletRequest request) {
        OrganizationContext c = ctx();
        return service.saveAttributes(org(c), c.userId(), request.getRemoteAddr(), id, body);
    }

    @GetMapping("/{id}/documentos")
    @PreAuthorize("@rbac.can('documentos/due','view')")
    public List<DueDocumentView> documentos(@PathVariable UUID id) {
        return service.documents(org(), id);
    }

    @GetMapping("/{id}/validacoes")
    @PreAuthorize("@rbac.can('documentos/due','view')")
    public List<DueValidationView> validacoes(@PathVariable UUID id) {
        return service.validations(org(), id);
    }

    @GetMapping("/{id}/timeline")
    @PreAuthorize("@rbac.can('documentos/due','view')")
    public List<DueTimelineView> timeline(@PathVariable UUID id) {
        return service.timeline(org(), id);
    }

    @GetMapping("/{id}/auditoria")
    @PreAuthorize("@rbac.can('documentos/due','view')")
    public List<DueAuditView> auditoria(@PathVariable UUID id) {
        return service.audit(org(), id);
    }

    @PostMapping("/{id}/status")
    @PreAuthorize("@rbac.can('documentos/due','edit')")
    public DueView status(@PathVariable UUID id, @RequestBody StatusCommand body, HttpServletRequest request) {
        OrganizationContext c = ctx();
        return service.changeStatus(org(c), c.userId(), request.getRemoteAddr(), id, body);
    }

    @GetMapping("/{id}/pdf")
    @PreAuthorize("@rbac.can('documentos/due','view')")
    public ResponseEntity<byte[]> pdf(@PathVariable UUID id) {
        return file(service.pdf(org(), id), MediaType.APPLICATION_PDF, "due-" + id + ".pdf");
    }

    @GetMapping("/{id}/xml")
    @PreAuthorize("@rbac.can('documentos/due','view')")
    public ResponseEntity<byte[]> xml(@PathVariable UUID id) {
        return file(service.xml(org(), id), MediaType.APPLICATION_XML, "due-conferencia-" + id + ".xml");
    }

    // ------------------------------------------------------------ etapa B

    @PostMapping(value = "/{id}/documentos", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("@rbac.can('documentos/due','edit')")
    public DocumentUploadView anexarDocumento(@PathVariable UUID id, @RequestParam("file") MultipartFile file,
            @RequestParam("docType") String docType, HttpServletRequest request) {
        if (file == null || file.isEmpty()) {
            throw DueException.invalid("Arquivo ausente ou vazio.");
        }
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw DueException.invalid("Falha ao ler o arquivo enviado.");
        }
        OrganizationContext c = ctx();
        return enrichment.upload(org(c), c.userId(), request.getRemoteAddr(), id, docType,
                file.getOriginalFilename(), bytes);
    }

    @PostMapping("/{id}/aplicar-sugestoes")
    @PreAuthorize("@rbac.can('documentos/due','edit')")
    public DueView aplicarSugestoes(@PathVariable UUID id, @RequestBody ApplySuggestionsCommand body,
            HttpServletRequest request) {
        OrganizationContext c = ctx();
        return enrichment.applySuggestions(org(c), c.userId(), request.getRemoteAddr(), id,
                body == null ? null : body.campos());
    }

    @GetMapping("/{id}/documentos/{docId}/download")
    @PreAuthorize("@rbac.can('documentos/due','view')")
    public DownloadView download(@PathVariable UUID id, @PathVariable UUID docId) {
        return enrichment.download(org(), id, docId);
    }

    @PostMapping("/{id}/ia/insights")
    @PreAuthorize("@rbac.can('documentos/due','edit')")
    public InsightView gerarInsights(@PathVariable UUID id, HttpServletRequest request) {
        OrganizationContext c = ctx();
        return enrichment.generateInsight(org(c), c.userId(), request.getRemoteAddr(), id);
    }

    @GetMapping("/{id}/ia/insights")
    @PreAuthorize("@rbac.can('documentos/due','view')")
    public InsightView insights(@PathVariable UUID id) {
        return enrichment.latestInsight(org(), id);
    }

    @PostMapping("/{id}/ia/atributos")
    @PreAuthorize("@rbac.can('documentos/due','edit')")
    public List<DueAttributeView> sugerirAtributos(@PathVariable UUID id, HttpServletRequest request) {
        OrganizationContext c = ctx();
        return enrichment.suggestAttributes(org(c), c.userId(), request.getRemoteAddr(), id);
    }

    @PostMapping("/{id}/siscomex/sincronizar")
    @PreAuthorize("@rbac.can('documentos/due','edit')")
    public DueView sincronizar(@PathVariable UUID id, @RequestBody(required = false) SyncCommand body,
            HttpServletRequest request) {
        OrganizationContext c = ctx();
        return enrichment.syncSiscomex(org(c), c.userId(), request.getRemoteAddr(), id,
                body == null ? null : body.numeroOficial());
    }

    private static ResponseEntity<byte[]> file(byte[] body, MediaType type, String name) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(name).build().toString())
                .contentType(type).body(body);
    }

    private static OrganizationContext ctx() {
        return OrganizationContextHolder.current();
    }

    private static UUID org(OrganizationContext c) {
        return UUID.fromString(c.organizationId().asString());
    }

    private static UUID org() {
        return org(ctx());
    }
}
