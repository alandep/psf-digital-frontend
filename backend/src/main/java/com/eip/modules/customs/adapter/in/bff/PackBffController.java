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
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import org.springframework.web.multipart.MultipartFile;

import com.eip.modules.customs.application.PackEnrichmentService;
import com.eip.modules.customs.application.PackEnrichmentService.DownloadView;
import com.eip.modules.customs.application.PackEnrichmentService.InsightView;
import com.eip.modules.customs.application.PackEnrichmentService.UploadView;
import com.eip.modules.customs.application.PackService;
import com.eip.modules.customs.application.PackViews.DocumentView;
import com.eip.modules.customs.application.PackViews.ItemCommand;
import com.eip.modules.customs.application.PackViews.MetricsView;
import com.eip.modules.customs.application.PackViews.OptionsView;
import com.eip.modules.customs.application.PackViews.PackingListCommand;
import com.eip.modules.customs.application.PackViews.PackingListItemView;
import com.eip.modules.customs.application.PackViews.PackingListView;
import com.eip.modules.customs.application.PackViews.StatusCommand;
import com.eip.modules.customs.application.PackViews.TimelineView;
import com.eip.modules.customs.application.PackViews.ValidationView;
import com.eip.modules.customs.domain.model.PackModel.Filter;
import com.eip.platform.tenant.OrganizationContext;
import com.eip.platform.tenant.OrganizationContextHolder;

import lombok.RequiredArgsConstructor;

/**
 * BFF da Packing List (docs/packing-list-contract.md, secao 4, parte 1). RBAC da tela
 * {@code documentos/packing-list}. Arquivo/OCR, sugestoes, download e IA ficam na parte 2.
 */
@RestController
@RequestMapping("/bff/packing-lists")
@RequiredArgsConstructor
public class PackBffController {

    private static final MediaType CSV = MediaType.parseMediaType("text/csv;charset=UTF-8");

    private final PackService service;
    private final PackEnrichmentService enrichment;

    public record CamposCommand(List<String> campos) {
    }

    @GetMapping
    @PreAuthorize("@rbac.can('documentos/packing-list','view')")
    public List<PackingListView> list(@RequestParam(required = false) String status,
            @RequestParam(required = false) String comprador,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate inicio,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fim,
            @RequestParam(required = false) String q) {
        return service.list(org(), new Filter(status, comprador, inicio, fim, q));
    }

    @GetMapping("/metricas")
    @PreAuthorize("@rbac.can('documentos/packing-list','view')")
    public MetricsView metricas() {
        return service.metrics(org());
    }

    @GetMapping("/opcoes")
    @PreAuthorize("@rbac.can('documentos/packing-list','view')")
    public OptionsView opcoes() {
        return service.options(org());
    }

    @GetMapping("/relatorio.pdf")
    @PreAuthorize("@rbac.can('documentos/packing-list','view')")
    public ResponseEntity<byte[]> relatorioPdf(@RequestParam(required = false) String status,
            @RequestParam(required = false) String comprador,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate inicio,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fim,
            @RequestParam(required = false) String q) {
        return file(service.reportPdf(org(), new Filter(status, comprador, inicio, fim, q)),
                "relatorio-packing-lists.pdf", MediaType.APPLICATION_PDF);
    }

    @GetMapping("/relatorio.csv")
    @PreAuthorize("@rbac.can('documentos/packing-list','view')")
    public ResponseEntity<byte[]> relatorioCsv(@RequestParam(required = false) String status,
            @RequestParam(required = false) String comprador,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate inicio,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fim,
            @RequestParam(required = false) String q) {
        return file(service.reportCsv(org(), new Filter(status, comprador, inicio, fim, q)),
                "relatorio-packing-lists.csv", CSV);
    }

    @PostMapping
    @PreAuthorize("@rbac.can('documentos/packing-list','create')")
    public PackingListView criar(@RequestBody(required = false) PackingListCommand body) {
        OrganizationContext c = ctx();
        return service.create(org(c), c.userId(), body);
    }

    @PostMapping("/da-invoice/{invoiceId}")
    @PreAuthorize("@rbac.can('documentos/packing-list','create')")
    public PackingListView daInvoice(@PathVariable UUID invoiceId) {
        OrganizationContext c = ctx();
        return service.createFromInvoice(org(c), c.userId(), invoiceId);
    }

    @GetMapping("/{id}")
    @PreAuthorize("@rbac.can('documentos/packing-list','view')")
    public PackingListView detalhe(@PathVariable UUID id) {
        return service.get(org(), id);
    }

    @PutMapping("/{id}")
    @PreAuthorize("@rbac.can('documentos/packing-list','edit')")
    public PackingListView atualizar(@PathVariable UUID id, @RequestBody PackingListCommand body) {
        OrganizationContext c = ctx();
        return service.update(org(c), c.userId(), id, body);
    }

    @GetMapping("/{id}/itens")
    @PreAuthorize("@rbac.can('documentos/packing-list','view')")
    public List<PackingListItemView> itens(@PathVariable UUID id) {
        return service.items(org(), id);
    }

    @PutMapping("/{id}/itens")
    @PreAuthorize("@rbac.can('documentos/packing-list','edit')")
    public List<PackingListItemView> atualizarItens(@PathVariable UUID id, @RequestBody List<ItemCommand> body) {
        OrganizationContext c = ctx();
        return service.replaceItems(org(c), c.userId(), id, body);
    }

    @GetMapping("/{id}/validacoes")
    @PreAuthorize("@rbac.can('documentos/packing-list','view')")
    public List<ValidationView> validacoes(@PathVariable UUID id) {
        return service.validations(org(), id);
    }

    @GetMapping("/{id}/timeline")
    @PreAuthorize("@rbac.can('documentos/packing-list','view')")
    public List<TimelineView> timeline(@PathVariable UUID id) {
        return service.timeline(org(), id);
    }

    @GetMapping("/{id}/documentos")
    @PreAuthorize("@rbac.can('documentos/packing-list','view')")
    public List<DocumentView> documentos(@PathVariable UUID id) {
        return service.documents(org(), id);
    }

    @PostMapping("/{id}/validar")
    @PreAuthorize("@rbac.can('documentos/packing-list','edit')")
    public PackingListView validar(@PathVariable UUID id) {
        OrganizationContext c = ctx();
        return service.validate(org(c), c.userId(), id);
    }

    @PostMapping("/{id}/status")
    @PreAuthorize("@rbac.can('documentos/packing-list','edit')")
    public PackingListView status(@PathVariable UUID id, @RequestBody StatusCommand body) {
        OrganizationContext c = ctx();
        return service.changeStatus(org(c), c.userId(), id, body == null ? null : body.status(),
                body == null ? null : body.embarqueId(), body == null ? null : body.observacao());
    }

    @GetMapping("/{id}/pdf")
    @PreAuthorize("@rbac.can('documentos/packing-list','view')")
    public ResponseEntity<byte[]> pdf(@PathVariable UUID id) {
        return file(service.pdf(org(), id), "packing-list-" + id + ".pdf", MediaType.APPLICATION_PDF);
    }

    @PostMapping(value = "/{id}/arquivo", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("@rbac.can('documentos/packing-list','edit')")
    public UploadView arquivo(@PathVariable UUID id, @RequestParam("file") MultipartFile file)
            throws java.io.IOException {
        OrganizationContext c = ctx();
        return enrichment.upload(org(c), c.userId(), id, file.getOriginalFilename(), file.getBytes());
    }

    @PostMapping("/{id}/aplicar-sugestoes")
    @PreAuthorize("@rbac.can('documentos/packing-list','edit')")
    public PackingListView aplicarSugestoes(@PathVariable UUID id, @RequestBody CamposCommand body) {
        OrganizationContext c = ctx();
        return enrichment.applySuggestions(org(c), c.userId(), id, body == null ? null : body.campos());
    }

    @GetMapping("/{id}/arquivo/download")
    @PreAuthorize("@rbac.can('documentos/packing-list','view')")
    public DownloadView download(@PathVariable UUID id) {
        return enrichment.download(org(), id);
    }

    @PostMapping("/{id}/ia/insights")
    @PreAuthorize("@rbac.can('documentos/packing-list','edit')")
    public InsightView gerarInsights(@PathVariable UUID id) {
        OrganizationContext c = ctx();
        return enrichment.generateInsight(org(c), c.userId(), id);
    }

    @GetMapping("/{id}/ia/insights")
    @PreAuthorize("@rbac.can('documentos/packing-list','view')")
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
