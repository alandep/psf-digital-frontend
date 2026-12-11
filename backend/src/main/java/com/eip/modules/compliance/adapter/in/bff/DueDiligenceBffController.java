package com.eip.modules.compliance.adapter.in.bff;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.eip.modules.compliance.application.DueDiligenceApplicationService;
import com.eip.modules.compliance.application.DueDiligenceApplicationService.Detalhe;
import com.eip.modules.compliance.application.DueDiligenceApplicationService.Entrada;
import com.eip.modules.compliance.application.DueDiligenceApplicationService.Filtro;
import com.eip.modules.compliance.application.DueDiligenceApplicationService.Item;
import com.eip.modules.compliance.application.DueDiligenceApplicationService.Kpis;
import com.eip.modules.compliance.application.DueDiligenceApplicationService.Pagina;
import com.eip.modules.compliance.domain.model.ComplianceException;
import com.eip.modules.compliance.domain.port.out.DueDiligencePort;
import com.eip.modules.compliance.domain.port.out.DueDiligencePort.Linha;
import com.eip.modules.document.api.StoragePort;

import lombok.RequiredArgsConstructor;

/**
 * Tela Due Diligence (docs/due-diligence-contract.md): KPIs, abas, lista, Nova Screening, Resolucao, evidencias,
 * reverificacao e CSV. RBAC {@code compliance/due-diligence}. Vocabulario unico em portugues.
 */
@RestController
@RequestMapping("/bff/compliance/due-diligence")
@RequiredArgsConstructor
public class DueDiligenceBffController {

    static final String VIEW = "@rbac.can('compliance/due-diligence','view')";
    static final String CREATE = "@rbac.can('compliance/due-diligence','create')";
    static final String EDIT = "@rbac.can('compliance/due-diligence','edit')";
    static final String EXPORT = "@rbac.can('compliance/due-diligence','export')";

    private final DueDiligenceApplicationService service;

    public record ScreeningDTO(String id, String entityName, String entityType, String entityCountry,
            String entityCountryName, String document, String tipoScreening, String status, String riskLevel,
            String analistaId, String analistaNome, Instant createdAt, LocalDate prazoSla, Long diasRestantesSla,
            String resolucao, String justificativa, Instant resolvidoEm, String resolvidoPorNome, long version) {
    }

    public record PaginaDTO(List<ScreeningDTO> items, long total, int page, int size) {
    }

    public record KpisDTO(int totalScreenings, int pendentes, int sinalizados, int concluidos, int expirados,
            BigDecimal tempoMedioResolucaoDias, String semDadosMotivo) {
    }

    public record VerificacaoDTO(String tipo, String status, String motivo, Instant verificadoEm) {
    }

    public record SancaoDTO(String id, String listaNome, String entradaNome, int confiancaPercentual, String status) {
    }

    public record EventoDTO(String id, String evento, String detalhes, String usuarioNome, Instant ocorridoEm) {
    }

    public record ArquivoDTO(String id, String nome, String contentType, long tamanhoBytes, Instant enviadoEm) {
    }

    public record DetalheDTO(ScreeningDTO screening, List<VerificacaoDTO> verificacoes, List<SancaoDTO> sancoes,
            List<EventoDTO> historico, List<ArquivoDTO> arquivos) {
    }

    public record EntidadeDTO(String id, String origem, String nome, String tipoPessoa, String pais, String documento) {
    }

    public record OpcaoDTO(String id, String nome) {
    }

    public record NovaScreeningDTO(String entityName, String entityRef, String entityType, String country,
            String taxId, String screeningType, String analystId) {
    }

    public record ResolucaoDTO(String resolution, String justification, Long version, String analystId) {
    }

    public record DownloadDTO(String url, Instant expiresAt) {
    }

    @GetMapping
    @PreAuthorize(VIEW)
    public PaginaDTO listar(@RequestParam(required = false) String q,
            @RequestParam(required = false) String tipoScreening, @RequestParam(required = false) String risco,
            @RequestParam(required = false) String aba, @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        Pagina p = service.listar(new Filtro(q, tipoScreening, risco, aba), page, size);
        return new PaginaDTO(p.itens().stream().map(DueDiligenceBffController::dto).toList(), p.total(), p.page(),
                p.size());
    }

    @GetMapping("/kpis")
    @PreAuthorize(VIEW)
    public KpisDTO kpis(@RequestParam(required = false) String q,
            @RequestParam(required = false) String tipoScreening, @RequestParam(required = false) String risco) {
        Kpis k = service.kpis(new Filtro(q, tipoScreening, risco, null));
        return new KpisDTO(k.total(), k.pendentes(), k.sinalizados(), k.concluidos(), k.expirados(),
                k.tempoMedioResolucaoDias(), k.semDadosMotivo());
    }

    @GetMapping("/entidades")
    @PreAuthorize(VIEW)
    public List<EntidadeDTO> entidades() {
        return service.entidades().stream().map(e -> new EntidadeDTO(e.id(), e.origem(), e.nome(), e.tipoPessoa(),
                e.pais(), e.documento())).toList();
    }

    @GetMapping("/analistas")
    @PreAuthorize(VIEW)
    public List<OpcaoDTO> analistas() {
        return service.analistas().stream().map(a -> new OpcaoDTO(a.id().toString(), a.nome())).toList();
    }

    @GetMapping("/{id}")
    @PreAuthorize(VIEW)
    public DetalheDTO detalhe(@PathVariable UUID id) {
        return detalhe(service.detalhe(id));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(CREATE)
    public DetalheDTO criar(@RequestBody NovaScreeningDTO b) {
        if (b == null) {
            throw ComplianceException.unprocessable("VALIDATION_ERROR", "body", "Corpo ausente");
        }
        return detalhe(service.criar(new Entrada(b.entityName(), b.entityRef(), b.entityType(), b.country(), b.taxId(),
                b.screeningType(), uuid(b.analystId(), "analystId"))));
    }

    @PostMapping("/{id}/resolucao")
    @PreAuthorize(EDIT)
    public DetalheDTO resolver(@PathVariable UUID id, @RequestBody ResolucaoDTO b) {
        if (b == null) {
            throw ComplianceException.unprocessable("VALIDATION_ERROR", "body", "Corpo ausente");
        }
        return detalhe(service.resolver(id, b.resolution(), b.justification(), b.version(),
                uuid(b.analystId(), "analystId")));
    }

    @PostMapping("/{id}/reverificar")
    @PreAuthorize(EDIT)
    public DetalheDTO reverificar(@PathVariable UUID id) {
        return detalhe(service.reverificar(id));
    }

    @PostMapping(value = "/{id}/evidencias", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(EDIT)
    public ArquivoDTO evidencia(@PathVariable UUID id,
            @RequestParam(value = "file", required = false) MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw ComplianceException.unprocessable("VALIDATION_ERROR", "file", "Arquivo ausente ou vazio.");
        }
        try {
            return arquivo(service.anexarEvidencia(id, file.getOriginalFilename(), file.getBytes()));
        } catch (IOException e) {
            throw ComplianceException.unprocessable("VALIDATION_ERROR", "file", "Falha ao ler o arquivo enviado.");
        }
    }

    @GetMapping("/{id}/evidencias/{arquivoId}/download")
    @PreAuthorize(VIEW)
    public DownloadDTO download(@PathVariable UUID id, @PathVariable UUID arquivoId) {
        StoragePort.SignedUrl u = service.download(id, arquivoId);
        return new DownloadDTO(u.url(), u.expiresAt() == null ? null : u.expiresAt().toInstant());
    }

    @GetMapping("/relatorio.csv")
    @PreAuthorize(EXPORT)
    public ResponseEntity<byte[]> csv(@RequestParam(required = false) String q,
            @RequestParam(required = false) String tipoScreening, @RequestParam(required = false) String risco,
            @RequestParam(required = false) String aba) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename("due-diligence.csv").build().toString())
                .contentType(MediaType.parseMediaType("text/csv; charset=UTF-8"))
                .body(service.csv(new Filtro(q, tipoScreening, risco, aba)));
    }

    // ------------------------------------------------------------ mapeamento

    private static DetalheDTO detalhe(Detalhe d) {
        return new DetalheDTO(dto(d.item()),
                d.verificacoes().stream().map(v -> new VerificacaoDTO(v.tipo(), v.status(), v.motivo(),
                        v.verificadoEm())).toList(),
                d.sancoes().stream().map(v -> new SancaoDTO(v.id().toString(), v.listaNome(), v.entradaNome(),
                        (int) Math.round(v.similaridade() * 100), v.status())).toList(),
                d.historico().stream().map(e -> new EventoDTO(e.id().toString(), e.evento(), e.detalhes(),
                        e.usuarioNome(), e.ocorridoEm())).toList(),
                d.arquivos().stream().map(DueDiligenceBffController::arquivo).toList());
    }

    private static ScreeningDTO dto(Item i) {
        Linha l = i.linha();
        return new ScreeningDTO(l.id().toString(), l.entidadeNome(), l.tipoPessoa(), l.pais(), l.paisNome(),
                l.documento(), l.tipoScreening(), i.statusEfetivo().name(), l.risco(),
                l.analistaId() == null ? null : l.analistaId().toString(), l.analistaNome(), l.criadoEm(),
                l.prazoSla(), i.diasRestantesSla(), l.resolucao(), l.justificativa(), l.resolvidoEm(),
                l.resolvidoPorNome(), l.version());
    }

    private static ArquivoDTO arquivo(DueDiligencePort.Arquivo a) {
        return new ArquivoDTO(a.id().toString(), a.nome(), a.contentType(), a.tamanhoBytes(), a.enviadoEm());
    }

    private static UUID uuid(String v, String campo) {
        if (v == null || v.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(v.trim());
        } catch (IllegalArgumentException e) {
            throw ComplianceException.unprocessable("VALIDATION_ERROR", campo, "Identificador inv\u00e1lido");
        }
    }
}
