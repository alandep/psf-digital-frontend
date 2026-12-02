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

import com.eip.modules.customs.application.BlEnrichmentService;
import com.eip.modules.customs.application.BlEnrichmentService.DownloadView;
import com.eip.modules.customs.application.BlEnrichmentService.InsightView;
import com.eip.modules.customs.application.BlEnrichmentService.UploadView;
import com.eip.modules.customs.application.BlService;
import com.eip.modules.customs.application.BlViews.BillOfLadingView;
import com.eip.modules.customs.application.BlViews.BlCommand;
import com.eip.modules.customs.application.BlViews.DocumentView;
import com.eip.modules.customs.application.BlViews.MetricsView;
import com.eip.modules.customs.application.BlViews.OptionsView;
import com.eip.modules.customs.application.BlViews.StatusCommand;
import com.eip.modules.customs.application.BlViews.TimelineView;
import com.eip.modules.customs.application.BlViews.ValidationView;
import com.eip.modules.customs.domain.model.BlModel.Filter;
import com.eip.platform.tenant.OrganizationContext;
import com.eip.platform.tenant.OrganizationContextHolder;

import lombok.RequiredArgsConstructor;

/**
 * BFF do Bill of Lading (docs/bill-of-lading-contract.md, secao 4, parte 1). RBAC da tela
 * {@code documentos/bill-of-lading}. Parte 2: arquivo/OCR, sugestoes, download e IA.
 */
@RestController
@RequestMapping("/bff/bills-of-lading")
@RequiredArgsConstructor
public class BlBffController {

    private static final MediaType CSV = MediaType.parseMediaType("text/csv;charset=UTF-8");

    private final BlService service;
    private final BlEnrichmentService enrichment;

    public record CamposCommand(List<String> campos) {
    }

    @GetMapping
    @PreAuthorize("@rbac.can('documentos/bill-of-lading','view')")
    public List<BillOfLadingView> list(@RequestParam(required = false) String tipo,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate inicio,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fim,
            @RequestParam(required = false) String q) {
        return service.list(org(), new Filter(tipo, status, inicio, fim, q));
    }

    @GetMapping("/metricas")
    @PreAuthorize("@rbac.can('documentos/bill-of-lading','view')")
    public MetricsView metricas() {
        return service.metrics(org());
    }

    @GetMapping("/opcoes")
    @PreAuthorize("@rbac.can('documentos/bill-of-lading','view')")
    public OptionsView opcoes() {
        return service.options();
    }

    @GetMapping("/relatorio.pdf")
    @PreAuthorize("@rbac.can('documentos/bill-of-lading','view')")
    public ResponseEntity<byte[]> relatorioPdf(@RequestParam(required = false) String tipo,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate inicio,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fim,
            @RequestParam(required = false) String q) {
        return file(service.reportPdf(org(), new Filter(tipo, status, inicio, fim, q)),
                "relatorio-bills-of-lading.pdf", MediaType.APPLICATION_PDF);
    }

    @GetMapping("/relatorio.csv")
    @PreAuthorize("@rbac.can('documentos/bill-of-lading','view')")
    public ResponseEntity<byte[]> relatorioCsv(@RequestParam(required = false) String tipo,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate inicio,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fim,
            @RequestParam(required = false) String q) {
        return file(service.reportCsv(org(), new Filter(tipo, status, inicio, fim, q)),
                "relatorio-bills-of-lading.csv", CSV);
    }

    @PostMapping
    @PreAuthorize("@rbac.can('documentos/bill-of-lading','create')")
    public BillOfLadingView criar(@RequestBody(required = false) BlCommand body) {
        OrganizationContext c = ctx();
        return service.create(org(c), c.userId(), body);
    }

    @PostMapping("/da-invoice/{invoiceId}")
    @PreAuthorize("@rbac.can('documentos/bill-of-lading','create')")
    public BillOfLadingView daInvoice(@PathVariable UUID invoiceId) {
        OrganizationContext c = ctx();
        return service.createFromInvoice(org(c), c.userId(), invoiceId);
    }

    @GetMapping("/{id}")
    @PreAuthorize("@rbac.can('documentos/bill-of-lading','view')")
    public BillOfLadingView detalhe(@PathVariable UUID id) {
        return service.get(org(), id);
    }

    @PutMapping("/{id}")
    @PreAuthorize("@rbac.can('documentos/bill-of-lading','edit')")
    public BillOfLadingView atualizar(@PathVariable UUID id, @RequestBody BlCommand body) {
        OrganizationContext c = ctx();
        return service.update(org(c), c.userId(), id, body);
    }

    @GetMapping("/{id}/validacoes")
    @PreAuthorize("@rbac.can('documentos/bill-of-lading','view')")
    public List<ValidationView> validacoes(@PathVariable UUID id) {
        return service.validations(org(), id);
    }

    @GetMapping("/{id}/timeline")
    @PreAuthorize("@rbac.can('documentos/bill-of-lading','view')")
    public List<TimelineView> timeline(@PathVariable UUID id) {
        return service.timeline(org(), id);
    }

    @GetMapping("/{id}/documentos")
    @PreAuthorize("@rbac.can('documentos/bill-of-lading','view')")
    public List<DocumentView> documentos(@PathVariable UUID id) {
        return service.documents(org(), id);
    }

    @PostMapping("/{id}/validar")
    @PreAuthorize("@rbac.can('documentos/bill-of-lading','edit')")
    public BillOfLadingView validar(@PathVariable UUID id) {
        OrganizationContext c = ctx();
        return service.validate(org(c), c.userId(), id);
    }

    @PostMapping("/{id}/status")
    @PreAuthorize("@rbac.can('documentos/bill-of-lading','edit')")
    public BillOfLadingView status(@PathVariable UUID id, @RequestBody StatusCommand body) {
        OrganizationContext c = ctx();
        return service.changeStatus(org(c), c.userId(), id, body == null ? null : body.status(),
                body == null ? null : body.observacao());
    }

    @GetMapping("/{id}/pdf")
    @PreAuthorize("@rbac.can('documentos/bill-of-lading','view')")
    public ResponseEntity<byte[]> pdf(@PathVariable UUID id) {
        return file(service.pdf(org(), id), "bill-of-lading-" + id + ".pdf", MediaType.APPLICATION_PDF);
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
