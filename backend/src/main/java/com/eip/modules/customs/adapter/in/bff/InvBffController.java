package com.eip.modules.customs.adapter.in.bff;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.eip.modules.customs.application.InvEnrichmentService;
import com.eip.modules.customs.application.InvEnrichmentService.DownloadView;
import com.eip.modules.customs.application.InvEnrichmentService.InsightView;
import com.eip.modules.customs.application.InvEnrichmentService.UploadView;
import com.eip.modules.customs.application.InvService;
import com.eip.modules.customs.application.InvViews.InvoiceCommand;
import com.eip.modules.customs.application.InvViews.InvoiceMetricsView;
import com.eip.modules.customs.application.InvViews.InvoiceOptionsView;
import com.eip.modules.customs.application.InvViews.InvoiceProductView;
import com.eip.modules.customs.application.InvViews.InvoiceRelatedDocView;
import com.eip.modules.customs.application.InvViews.InvoiceTimelineView;
import com.eip.modules.customs.application.InvViews.InvoiceValidationView;
import com.eip.modules.customs.application.InvViews.InvoiceView;
import com.eip.modules.customs.application.InvViews.ItemCommand;
import com.eip.modules.customs.application.InvViews.RelatedDocCommand;
import com.eip.modules.customs.application.InvViews.StatusCommand;
import com.eip.modules.customs.domain.model.InvModel.Filter;
import com.eip.platform.tenant.OrganizationContext;
import com.eip.platform.tenant.OrganizationContextHolder;

import lombok.RequiredArgsConstructor;

/**
 * BFF da Commercial Invoice (docs/invoice-contract.md, secao 4, parte 1). RBAC da tela
 * {@code documentos/invoice}. Arquivo/OCR, aplicar sugestoes e IA ficam na parte 2.
 */
@RestController
@RequestMapping("/bff/invoices")
@RequiredArgsConstructor
public class InvBffController {

    private static final MediaType DOCX = MediaType
            .parseMediaType("application/vnd.openxmlformats-officedocument.wordprocessingml.document");

    private final InvService service;
    private final InvEnrichmentService enrichment;

    public record CamposCommand(List<String> campos) {
    }

    @GetMapping
    @PreAuthorize("@rbac.can('documentos/invoice','view')")
    public List<InvoiceView> list(@RequestParam(required = false) String status,
            @RequestParam(required = false) String comprador, @RequestParam(required = false) String pais,
            @RequestParam(required = false) String moeda, @RequestParam(required = false) String porto,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate inicio,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fim,
            @RequestParam(required = false) String q) {
        return service.list(org(), new Filter(status, comprador, pais, moeda, porto, inicio, fim, q));
    }

    @GetMapping("/metricas")
    @PreAuthorize("@rbac.can('documentos/invoice','view')")
    public InvoiceMetricsView metricas() {
        return service.metrics(org());
    }

    @GetMapping("/opcoes")
    @PreAuthorize("@rbac.can('documentos/invoice','view')")
    public InvoiceOptionsView opcoes() {
        return service.options(org());
    }

    @GetMapping("/relatorio.pdf")
    @PreAuthorize("@rbac.can('documentos/invoice','view')")
    public ResponseEntity<byte[]> relatorioPdf(@RequestParam(required = false) String status,
            @RequestParam(required = false) String comprador, @RequestParam(required = false) String pais,
            @RequestParam(required = false) String moeda, @RequestParam(required = false) String porto,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate inicio,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fim,
            @RequestParam(required = false) String q) {
        return file(service.reportPdf(org(), new Filter(status, comprador, pais, moeda, porto, inicio, fim, q)),
                "relatorio-invoices.pdf", MediaType.APPLICATION_PDF);
    }

    @GetMapping("/relatorio.docx")
    @PreAuthorize("@rbac.can('documentos/invoice','view')")
    public ResponseEntity<byte[]> relatorioDocx(@RequestParam(required = false) String status,
            @RequestParam(required = false) String comprador, @RequestParam(required = false) String pais,
            @RequestParam(required = false) String moeda, @RequestParam(required = false) String porto,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate inicio,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fim,
            @RequestParam(required = false) String q) {
        return file(service.reportDocx(org(), new Filter(status, comprador, pais, moeda, porto, inicio, fim, q)),
                "relatorio-invoices.docx", DOCX);
    }

    @PostMapping
    @PreAuthorize("@rbac.can('documentos/invoice','create')")
    public InvoiceView criar(@RequestBody(required = false) InvoiceCommand body) {
        OrganizationContext c = ctx();
        return service.create(org(c), c.userId(), body);
    }

    @PostMapping("/da-exportacao/{exportId}")
    @PreAuthorize("@rbac.can('documentos/invoice','create')")
    public InvoiceView daExportacao(@PathVariable UUID exportId) {
        OrganizationContext c = ctx();
        return service.createFromExport(org(c), c.userId(), exportId);
    }

    @GetMapping("/{id}")
    @PreAuthorize("@rbac.can('documentos/invoice','view')")
    public InvoiceView detalhe(@PathVariable UUID id) {
        return service.get(org(), id);
    }

    @PutMapping("/{id}")
    @PreAuthorize("@rbac.can('documentos/invoice','edit')")
    public InvoiceView atualizar(@PathVariable UUID id, @RequestBody InvoiceCommand body) {
        OrganizationContext c = ctx();
        return service.update(org(c), c.userId(), id, body);
    }

    @GetMapping("/{id}/itens")
    @PreAuthorize("@rbac.can('documentos/invoice','view')")
    public List<InvoiceProductView> itens(@PathVariable UUID id) {
        return service.items(org(), id);
    }

    @PutMapping("/{id}/itens")
    @PreAuthorize("@rbac.can('documentos/invoice','edit')")
    public List<InvoiceProductView> atualizarItens(@PathVariable UUID id, @RequestBody List<ItemCommand> body) {
        OrganizationContext c = ctx();
        return service.replaceItems(org(c), c.userId(), id, body);
    }

    @PostMapping("/{id}/duplicar")
    @PreAuthorize("@rbac.can('documentos/invoice','create')")
    public InvoiceView duplicar(@PathVariable UUID id) {
        OrganizationContext c = ctx();
        return service.duplicate(org(c), c.userId(), id);
    }

    @GetMapping("/{id}/validacoes")
    @PreAuthorize("@rbac.can('documentos/invoice','view')")
    public List<InvoiceValidationView> validacoes(@PathVariable UUID id) {
        return service.validations(org(), id);
    }

    @GetMapping("/{id}/timeline")
    @PreAuthorize("@rbac.can('documentos/invoice','view')")
    public List<InvoiceTimelineView> timeline(@PathVariable UUID id) {
        return service.timeline(org(), id);
    }

    @GetMapping("/{id}/documentos")
    @PreAuthorize("@rbac.can('documentos/invoice','view')")
    public List<InvoiceRelatedDocView> documentos(@PathVariable UUID id) {
        return service.documents(org(), id);
    }

    @PostMapping("/{id}/validar")
    @PreAuthorize("@rbac.can('documentos/invoice','edit')")
    public InvoiceView validar(@PathVariable UUID id) {
        OrganizationContext c = ctx();
        return service.validate(org(c), c.userId(), id);
    }

    @PostMapping("/{id}/status")
    @PreAuthorize("@rbac.can('documentos/invoice','edit')")
    public InvoiceView status(@PathVariable UUID id, @RequestBody StatusCommand body) {
        OrganizationContext c = ctx();
        return service.changeStatus(org(c), c.userId(), id, body == null ? null : body.status(),
                body == null ? null : body.observacao());
    }

    @PostMapping("/{id}/documentos")
    @PreAuthorize("@rbac.can('documentos/invoice','edit')")
    public InvoiceRelatedDocView vincular(@PathVariable UUID id, @RequestBody RelatedDocCommand body) {
        OrganizationContext c = ctx();
        return service.addDocument(org(c), c.userId(), id, body);
    }

    @DeleteMapping("/{id}/documentos/{docId}")
    @PreAuthorize("@rbac.can('documentos/invoice','edit')")
    public ResponseEntity<Void> desvincular(@PathVariable UUID id, @PathVariable UUID docId) {
        OrganizationContext c = ctx();
        service.removeDocument(org(c), c.userId(), id, docId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/{id}/pdf")
    @PreAuthorize("@rbac.can('documentos/invoice','view')")
    public ResponseEntity<byte[]> pdf(@PathVariable UUID id) {
        return file(service.pdf(org(), id), "invoice-" + id + ".pdf", MediaType.APPLICATION_PDF);
    }

    @GetMapping("/{id}/docx")
    @PreAuthorize("@rbac.can('documentos/invoice','view')")
    public ResponseEntity<byte[]> docx(@PathVariable UUID id) {
        return file(service.docx(org(), id), "invoice-" + id + ".docx", DOCX);
    }

    @PostMapping(value = "/{id}/arquivo", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("@rbac.can('documentos/invoice','edit')")
    public UploadView arquivo(@PathVariable UUID id, @RequestParam("file") MultipartFile file) throws java.io.IOException {
        OrganizationContext c = ctx();
        return enrichment.upload(org(c), c.userId(), id, file.getOriginalFilename(), file.getBytes());
    }

    @PostMapping("/{id}/aplicar-sugestoes")
    @PreAuthorize("@rbac.can('documentos/invoice','edit')")
    public InvoiceView aplicarSugestoes(@PathVariable UUID id, @RequestBody CamposCommand body) {
        OrganizationContext c = ctx();
        return enrichment.applySuggestions(org(c), c.userId(), id, body == null ? null : body.campos());
    }

    @GetMapping("/{id}/arquivo/download")
    @PreAuthorize("@rbac.can('documentos/invoice','view')")
    public DownloadView download(@PathVariable UUID id) {
        return enrichment.download(org(), id);
    }

    @PostMapping("/{id}/ia/insights")
    @PreAuthorize("@rbac.can('documentos/invoice','edit')")
    public InsightView gerarInsights(@PathVariable UUID id) {
        OrganizationContext c = ctx();
        return enrichment.generateInsight(org(c), c.userId(), id);
    }

    @GetMapping("/{id}/ia/insights")
    @PreAuthorize("@rbac.can('documentos/invoice','view')")
    public InsightView insights(@PathVariable UUID id) {
        return enrichment.latestInsight(org(), id);
    }
    private static ResponseEntity<byte[]> file(byte[] body, String name, MediaType type) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(name).build().toString())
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
