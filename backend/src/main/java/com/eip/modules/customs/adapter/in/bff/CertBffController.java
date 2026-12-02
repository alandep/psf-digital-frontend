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

import com.eip.modules.customs.application.CertEnrichmentService;
import com.eip.modules.customs.application.CertEnrichmentService.DownloadView;
import com.eip.modules.customs.application.CertEnrichmentService.InsightView;
import com.eip.modules.customs.application.CertEnrichmentService.UploadView;
import com.eip.modules.customs.application.CertService;
import com.eip.modules.customs.application.CertViews.CertCommand;
import com.eip.modules.customs.application.CertViews.CertMetricsView;
import com.eip.modules.customs.application.CertViews.CertOptionsView;
import com.eip.modules.customs.application.CertViews.CertRelatedDocView;
import com.eip.modules.customs.application.CertViews.CertTimelineView;
import com.eip.modules.customs.application.CertViews.CertValidationView;
import com.eip.modules.customs.application.CertViews.CertView;
import com.eip.modules.customs.application.CertViews.CountryRequirementView;
import com.eip.modules.customs.application.CertViews.RelatedDocCommand;
import com.eip.modules.customs.application.CertViews.RequirementCommand;
import com.eip.modules.customs.application.CertViews.StatusCommand;
import com.eip.modules.customs.domain.model.CertModel.Filter;
import com.eip.platform.tenant.OrganizationContext;
import com.eip.platform.tenant.OrganizationContextHolder;

import lombok.RequiredArgsConstructor;

/**
 * BFF dos certificados de exportacao (docs/certificados-contract.md, secao 4, parte 1). RBAC da tela
 * {@code documentos/certificados}. Arquivo/OCR e IA ficam na parte 2.
 */
@RestController
@RequestMapping("/bff/certificados")
@RequiredArgsConstructor
public class CertBffController {

    private final CertService service;
    private final CertEnrichmentService enrichment;

    public record CamposCommand(List<String> campos) {
    }

    @GetMapping
    @PreAuthorize("@rbac.can('documentos/certificados','view')")
    public List<CertView> list(@RequestParam(required = false) String tipo,
            @RequestParam(required = false) String status, @RequestParam(required = false) String pais,
            @RequestParam(required = false) String produto, @RequestParam(required = false) String orgao,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate validadeInicio,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate validadeFim,
            @RequestParam(required = false) String q) {
        return service.list(org(), new Filter(tipo, status, pais, produto, orgao, validadeInicio, validadeFim, q));
    }

    @GetMapping("/metricas")
    @PreAuthorize("@rbac.can('documentos/certificados','view')")
    public CertMetricsView metricas() {
        return service.metrics(org());
    }

    @GetMapping("/opcoes")
    @PreAuthorize("@rbac.can('documentos/certificados','view')")
    public CertOptionsView opcoes() {
        return service.options(org());
    }

    @GetMapping("/relatorio.pdf")
    @PreAuthorize("@rbac.can('documentos/certificados','view')")
    public ResponseEntity<byte[]> relatorio(@RequestParam(required = false) String tipo,
            @RequestParam(required = false) String status, @RequestParam(required = false) String pais,
            @RequestParam(required = false) String produto, @RequestParam(required = false) String orgao,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate validadeInicio,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate validadeFim,
            @RequestParam(required = false) String q) {
        return file(service.reportPdf(org(),
                new Filter(tipo, status, pais, produto, orgao, validadeInicio, validadeFim, q)),
                "relatorio-certificados.pdf");
    }

    @GetMapping("/exigencias")
    @PreAuthorize("@rbac.can('documentos/certificados','view')")
    public List<CountryRequirementView> exigencias() {
        return service.requirements(org());
    }

    @PostMapping("/exigencias")
    @PreAuthorize("@rbac.can('documentos/certificados','create')")
    public CountryRequirementView criarExigencia(@RequestBody RequirementCommand body) {
        return service.createRequirement(org(), body);
    }

    @PutMapping("/exigencias/{id}")
    @PreAuthorize("@rbac.can('documentos/certificados','edit')")
    public CountryRequirementView atualizarExigencia(@PathVariable UUID id, @RequestBody RequirementCommand body) {
        return service.updateRequirement(org(), id, body);
    }

    @DeleteMapping("/exigencias/{id}")
    @PreAuthorize("@rbac.can('documentos/certificados','edit')")
    public ResponseEntity<Void> removerExigencia(@PathVariable UUID id) {
        service.deleteRequirement(org(), id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping
    @PreAuthorize("@rbac.can('documentos/certificados','create')")
    public CertView criar(@RequestBody CertCommand body) {
        OrganizationContext c = ctx();
        return service.create(org(c), c.userId(), body);
    }

    @GetMapping("/{id}")
    @PreAuthorize("@rbac.can('documentos/certificados','view')")
    public CertView detalhe(@PathVariable UUID id) {
        return service.get(org(), id);
    }

    @PutMapping("/{id}")
    @PreAuthorize("@rbac.can('documentos/certificados','edit')")
    public CertView atualizar(@PathVariable UUID id, @RequestBody CertCommand body) {
        OrganizationContext c = ctx();
        return service.update(org(c), c.userId(), id, body);
    }

    @GetMapping("/{id}/validacoes")
    @PreAuthorize("@rbac.can('documentos/certificados','view')")
    public List<CertValidationView> validacoes(@PathVariable UUID id) {
        return service.validations(org(), id);
    }

    @GetMapping("/{id}/timeline")
    @PreAuthorize("@rbac.can('documentos/certificados','view')")
    public List<CertTimelineView> timeline(@PathVariable UUID id) {
        return service.timeline(org(), id);
    }

    @GetMapping("/{id}/documentos")
    @PreAuthorize("@rbac.can('documentos/certificados','view')")
    public List<CertRelatedDocView> documentos(@PathVariable UUID id) {
        return service.documents(org(), id);
    }

    @GetMapping("/{id}/exigencias")
    @PreAuthorize("@rbac.can('documentos/certificados','view')")
    public List<CountryRequirementView> exigenciasAplicaveis(@PathVariable UUID id) {
        return service.applicableRequirements(org(), id);
    }

    @PostMapping("/{id}/validar")
    @PreAuthorize("@rbac.can('documentos/certificados','edit')")
    public CertView validar(@PathVariable UUID id) {
        OrganizationContext c = ctx();
        return service.validate(org(c), c.userId(), id);
    }

    @PostMapping("/{id}/status")
    @PreAuthorize("@rbac.can('documentos/certificados','edit')")
    public CertView status(@PathVariable UUID id, @RequestBody StatusCommand body) {
        OrganizationContext c = ctx();
        return service.changeStatus(org(c), c.userId(), id, body == null ? null : body.status(),
                body == null ? null : body.observacao());
    }

    @PostMapping("/{id}/renovar")
    @PreAuthorize("@rbac.can('documentos/certificados','create')")
    public CertView renovar(@PathVariable UUID id) {
        OrganizationContext c = ctx();
        return service.renew(org(c), c.userId(), id);
    }

    @PostMapping("/{id}/documentos")
    @PreAuthorize("@rbac.can('documentos/certificados','edit')")
    public CertRelatedDocView vincular(@PathVariable UUID id, @RequestBody RelatedDocCommand body) {
        OrganizationContext c = ctx();
        return service.addDocument(org(c), c.userId(), id, body);
    }

    @DeleteMapping("/{id}/documentos/{docId}")
    @PreAuthorize("@rbac.can('documentos/certificados','edit')")
    public ResponseEntity<Void> desvincular(@PathVariable UUID id, @PathVariable UUID docId) {
        OrganizationContext c = ctx();
        service.removeDocument(org(c), c.userId(), id, docId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/{id}/pdf")
    @PreAuthorize("@rbac.can('documentos/certificados','view')")
    public ResponseEntity<byte[]> pdf(@PathVariable UUID id) {
        return file(service.pdf(org(), id), "certificado-" + id + ".pdf");
    }

    @PostMapping(value = "/{id}/arquivo", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("@rbac.can('documentos/certificados','edit')")
    public UploadView arquivo(@PathVariable UUID id, @RequestParam("file") MultipartFile file) throws java.io.IOException {
        OrganizationContext c = ctx();
        return enrichment.upload(org(c), c.userId(), id, file.getOriginalFilename(), file.getBytes());
    }

    @PostMapping("/{id}/aplicar-sugestoes")
    @PreAuthorize("@rbac.can('documentos/certificados','edit')")
    public CertView aplicarSugestoes(@PathVariable UUID id, @RequestBody CamposCommand body) {
        OrganizationContext c = ctx();
        return enrichment.applySuggestions(org(c), c.userId(), id, body == null ? null : body.campos());
    }

    @GetMapping("/{id}/arquivo/download")
    @PreAuthorize("@rbac.can('documentos/certificados','view')")
    public DownloadView download(@PathVariable UUID id) {
        return enrichment.download(org(), id);
    }

    @PostMapping("/{id}/ia/insights")
    @PreAuthorize("@rbac.can('documentos/certificados','edit')")
    public InsightView gerarInsights(@PathVariable UUID id) {
        OrganizationContext c = ctx();
        return enrichment.generateInsight(org(c), c.userId(), id);
    }

    @GetMapping("/{id}/ia/insights")
    @PreAuthorize("@rbac.can('documentos/certificados','view')")
    public InsightView insights(@PathVariable UUID id) {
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
