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

import jakarta.servlet.http.HttpServletRequest;

import com.eip.modules.customs.application.ReEnrichmentService;
import com.eip.modules.customs.application.ReService;
import com.eip.modules.customs.application.ReViews.ConvertResultView;
import com.eip.modules.customs.application.ReViews.ImportResultView;
import com.eip.modules.customs.application.ReViews.ReInsightView;
import com.eip.modules.customs.application.ReViews.ReCommand;
import com.eip.modules.customs.application.ReViews.ReDivergenceView;
import com.eip.modules.customs.application.ReViews.ReDocumentView;
import com.eip.modules.customs.application.ReViews.ReMetricsView;
import com.eip.modules.customs.application.ReViews.ReOptionsView;
import com.eip.modules.customs.application.ReViews.ReProductView;
import com.eip.modules.customs.application.ReViews.ReTimelineView;
import com.eip.modules.customs.application.ReViews.ReView;
import com.eip.modules.customs.domain.model.ReModel.Filter;
import com.eip.platform.tenant.OrganizationContext;
import com.eip.platform.tenant.OrganizationContextHolder;

import lombok.RequiredArgsConstructor;

/**
 * BFF do RE legado (contrato docs/re-contract.md, secao B, parte 1). RBAC da tela {@code documentos/re}.
 * Importacao, conversao em DU-E e IA ficam na parte 2.
 */
@RestController
@RequestMapping("/bff/re")
@RequiredArgsConstructor
public class ReBffController {

    private final ReService service;
    private final ReEnrichmentService enrichment;

    @GetMapping
    @PreAuthorize("@rbac.can('documentos/re','view')")
    public List<ReView> list(@RequestParam(required = false) String status,
            @RequestParam(required = false) String exportador, @RequestParam(required = false) String pais,
            @RequestParam(required = false) String produto,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate inicio,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fim,
            @RequestParam(required = false) String vinculoDue, @RequestParam(required = false) String q) {
        return service.list(org(), new Filter(status, exportador, pais, produto, inicio, fim, vinculoDue, q));
    }

    @GetMapping("/metricas")
    @PreAuthorize("@rbac.can('documentos/re','view')")
    public ReMetricsView metricas() {
        return service.metrics(org());
    }

    @GetMapping("/opcoes")
    @PreAuthorize("@rbac.can('documentos/re','view')")
    public ReOptionsView opcoes() {
        return service.options(org());
    }

    @GetMapping("/relatorio.pdf")
    @PreAuthorize("@rbac.can('documentos/re','view')")
    public ResponseEntity<byte[]> relatorio(@RequestParam(required = false) String status,
            @RequestParam(required = false) String exportador, @RequestParam(required = false) String pais,
            @RequestParam(required = false) String produto,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate inicio,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fim,
            @RequestParam(required = false) String vinculoDue, @RequestParam(required = false) String q) {
        byte[] body = service.reportPdf(org(),
                new Filter(status, exportador, pais, produto, inicio, fim, vinculoDue, q));
        return file(body, "relatorio-re.pdf");
    }

    @PostMapping
    @PreAuthorize("@rbac.can('documentos/re','create')")
    public ReView criar(@RequestBody ReCommand body) {
        OrganizationContext c = ctx();
        return service.create(org(c), c.userId(), body);
    }

    @GetMapping("/{id}")
    @PreAuthorize("@rbac.can('documentos/re','view')")
    public ReView detalhe(@PathVariable UUID id) {
        return service.get(org(), id);
    }

    @PutMapping("/{id}")
    @PreAuthorize("@rbac.can('documentos/re','edit')")
    public ReView atualizar(@PathVariable UUID id, @RequestBody ReCommand body) {
        OrganizationContext c = ctx();
        return service.update(org(c), c.userId(), id, body);
    }

    @GetMapping("/{id}/itens")
    @PreAuthorize("@rbac.can('documentos/re','view')")
    public List<ReProductView> itens(@PathVariable UUID id) {
        return service.items(org(), id);
    }

    @GetMapping("/{id}/documentos")
    @PreAuthorize("@rbac.can('documentos/re','view')")
    public List<ReDocumentView> documentos(@PathVariable UUID id) {
        return service.documents(org(), id);
    }

    @GetMapping("/{id}/divergencias")
    @PreAuthorize("@rbac.can('documentos/re','view')")
    public List<ReDivergenceView> divergencias(@PathVariable UUID id) {
        return service.divergences(org(), id);
    }

    @GetMapping("/{id}/timeline")
    @PreAuthorize("@rbac.can('documentos/re','view')")
    public List<ReTimelineView> timeline(@PathVariable UUID id) {
        return service.timeline(org(), id);
    }

    @PostMapping("/{id}/validar")
    @PreAuthorize("@rbac.can('documentos/re','edit')")
    public ReView validar(@PathVariable UUID id) {
        OrganizationContext c = ctx();
        return service.validate(org(c), c.userId(), id);
    }

    @PostMapping("/{id}/arquivar")
    @PreAuthorize("@rbac.can('documentos/re','edit')")
    public ReView arquivar(@PathVariable UUID id) {
        OrganizationContext c = ctx();
        return service.archive(org(c), c.userId(), id);
    }

    @GetMapping("/{id}/pdf")
    @PreAuthorize("@rbac.can('documentos/re','view')")
    public ResponseEntity<byte[]> pdf(@PathVariable UUID id) {
        return file(service.pdf(org(), id), "re-" + id + ".pdf");
    }

    @GetMapping("/importar/modelo")
    @PreAuthorize("@rbac.can('documentos/re','view')")
    public ResponseEntity<byte[]> modelo() {
        byte[] body = enrichment.csvTemplate().getBytes(java.nio.charset.StandardCharsets.UTF_8);
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                .filename("modelo-importacao-re.csv").build().toString())
                .contentType(MediaType.parseMediaType("text/csv; charset=UTF-8")).body(body);
    }

    @PostMapping(value = "/importar", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("@rbac.can('documentos/re','create')")
    public ImportResultView importar(@RequestParam("file") MultipartFile file) throws java.io.IOException {
        OrganizationContext c = ctx();
        return enrichment.importFile(org(c), c.userId(), file.getOriginalFilename(), file.getBytes());
    }

    @PostMapping("/{id}/converter")
    @PreAuthorize("@rbac.can('documentos/re','edit')")
    public ConvertResultView converter(@PathVariable UUID id, HttpServletRequest request) {
        OrganizationContext c = ctx();
        return enrichment.convert(org(c), c.userId(), request.getRemoteAddr(), id);
    }

    @PostMapping("/{id}/ia/insights")
    @PreAuthorize("@rbac.can('documentos/re','edit')")
    public ReInsightView gerarInsights(@PathVariable UUID id) {
        OrganizationContext c = ctx();
        return enrichment.generateInsight(org(c), c.userId(), id);
    }

    @GetMapping("/{id}/ia/insights")
    @PreAuthorize("@rbac.can('documentos/re','view')")
    public ReInsightView insights(@PathVariable UUID id) {
        return enrichment.latestInsight(org(), id);
    }

    private static ResponseEntity<byte[]> file(byte[] body, String name) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(name).build().toString())
                .contentType(MediaType.APPLICATION_PDF).body(body);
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
