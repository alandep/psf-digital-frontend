package com.eip.modules.compliance.adapter.in.bff;

import java.io.IOException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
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
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.eip.modules.compliance.ai.ComplianceAiService.Insight;
import com.eip.modules.compliance.application.SancoesApplicationService;
import com.eip.modules.compliance.application.SancoesApplicationService.EntidadeEntrada;
import com.eip.modules.compliance.application.SancoesApplicationService.Filtro;
import com.eip.modules.compliance.application.SancoesApplicationService.Importacao;
import com.eip.modules.compliance.application.SancoesApplicationService.Kpis;
import com.eip.modules.compliance.application.SancoesApplicationService.ListaEntrada;
import com.eip.modules.compliance.application.SancoesApplicationService.Pagina;
import com.eip.modules.compliance.domain.model.ComplianceException;
import com.eip.modules.compliance.domain.port.out.RelatorioTabelaPdfPort;
import com.eip.modules.compliance.domain.port.out.SancoesPort;
import com.eip.modules.compliance.domain.port.out.SancoesPort.Verificacao;
import com.eip.modules.compliance.domain.port.out.TenantNomePort;
import com.eip.modules.compliance.domain.sancoes.ImportadorSancoes;
import com.eip.platform.tenant.OrganizationContextHolder;

import lombok.RequiredArgsConstructor;

/**
 * Tela Sancoes (docs/sancoes-contract.md): KPIs, filtros, resultados, Nova Verificacao, Re-verificar, decisao do
 * analista, listas (cadastro, importacao CSV, leitura de fonte oficial), CSV/PDF e resumo de IA. RBAC
 * {@code compliance/sancoes}.
 */
@RestController
@RequestMapping("/bff/compliance/sancoes")
@RequiredArgsConstructor
public class SancoesBffController {

    static final String VIEW = "@rbac.can('compliance/sancoes','view')";
    static final String CREATE = "@rbac.can('compliance/sancoes','create')";
    static final String EDIT = "@rbac.can('compliance/sancoes','edit')";
    static final String EXPORT = "@rbac.can('compliance/sancoes','export')";
    private static final ZoneId FUSO = ZoneId.of("America/Sao_Paulo");

    private final SancoesApplicationService service;
    private final RelatorioTabelaPdfPort pdf;
    private final TenantNomePort tenantNome;

    public record KpisDTO(long entidadesMonitoradas, long matchesEncontrados, long listasAtivas,
            Instant ultimaVerificacao, String semDadosMotivo) {
    }

    public record VerificacaoDTO(String id, String entidadeNome, String entidadeDocumento, String entidadeTipo,
            String entidadePais, String listaId, String listaNome, String entradaListaId, String entradaNome,
            String entradaMotivo, int confiancaPercentual, String status, Instant ultimaVerificacao,
            String decididoPorNome, Instant decididoEm, String justificativa, String screeningId, long version) {
    }

    public record PaginaDTO(List<VerificacaoDTO> items, long total, int page, int size, String naoConfigurado) {
    }

    public record ListaDTO(String id, String codigo, String nome, String origem, String fonteUrl,
            Instant ultimaAtualizacao, boolean ativa, long totalEntradas, long version) {
    }

    public record EventoDTO(String id, String evento, String origem, Integer numeroEntradas, String hashArquivo,
            String usuarioNome, Instant ocorridoEm) {
    }

    public record DetalheDTO(VerificacaoDTO verificacao, List<EventoDTO> historico) {
    }

    public record LinhaRejeitadaDTO(int linha, String motivo) {
    }

    public record ImportacaoDTO(int importadas, int rejeitadas, List<LinhaRejeitadaDTO> linhasRejeitadas,
            int duplicadasFundidas, boolean aplicada) {
    }

    public record NovaVerificacaoDTO(String entityName, String taxId, String country, String entityType) {
    }

    public record DecisaoDTO(String status, String justification, Long version) {
    }

    public record IaDTO(String summary, List<String> suggestions, String model, Instant generatedAt, boolean cached) {
    }

    public record LayoutDTO(List<String> colunas, String separador, String separadorMultiplos, long tamanhoMaximoBytes) {
    }

    @GetMapping("/kpis")
    @PreAuthorize(VIEW)
    public KpisDTO kpis() {
        Kpis k = service.kpis();
        return new KpisDTO(k.entidadesMonitoradas(), k.matchesEncontrados(), k.listasAtivas(), k.ultimaVerificacao(),
                k.semDadosMotivo());
    }

    @GetMapping
    @PreAuthorize(VIEW)
    public PaginaDTO listar(@RequestParam(required = false) String q, @RequestParam(required = false) UUID listaId,
            @RequestParam(required = false) String status, @RequestParam(required = false) String tipoEntidade,
            @RequestParam(required = false) Integer page, @RequestParam(required = false) Integer size) {
        Pagina p = service.listar(new Filtro(q, listaId, status, tipoEntidade), page, size);
        return new PaginaDTO(p.itens().stream().map(SancoesBffController::dto).toList(), p.total(), p.page(),
                p.size(), p.naoConfigurado());
    }

    @GetMapping("/layout")
    @PreAuthorize(VIEW)
    public LayoutDTO layout() {
        return new LayoutDTO(ImportadorSancoes.COLUNAS, String.valueOf(ImportadorSancoes.SEPARADOR_CAMPOS),
                String.valueOf(ImportadorSancoes.SEPARADOR_MULTIPLOS), SancoesApplicationService.MAX_BYTES);
    }

    @GetMapping("/{id}")
    @PreAuthorize(VIEW)
    public DetalheDTO detalhe(@PathVariable UUID id) {
        SancoesApplicationService.Detalhe d = service.detalhe(id);
        return new DetalheDTO(dto(d.verificacao()), d.historico().stream().map(SancoesBffController::evento).toList());
    }

    @PostMapping("/nova-verificacao")
    @PreAuthorize(CREATE)
    public List<VerificacaoDTO> novaVerificacao(@RequestBody NovaVerificacaoDTO b) {
        if (b == null) {
            throw ComplianceException.unprocessable("VALIDATION_ERROR", "body", "Corpo ausente");
        }
        return service.novaVerificacao(new EntidadeEntrada(b.entityName(), b.taxId(), b.country(), b.entityType()))
                .stream().map(SancoesBffController::dto).toList();
    }

    @PostMapping("/{id}/reverificar")
    @PreAuthorize(EDIT)
    public List<VerificacaoDTO> reverificar(@PathVariable UUID id) {
        return service.reverificar(id).stream().map(SancoesBffController::dto).toList();
    }

    @PostMapping("/{id}/decisao")
    @PreAuthorize(EDIT)
    public VerificacaoDTO decidir(@PathVariable UUID id, @RequestBody DecisaoDTO b) {
        if (b == null) {
            throw ComplianceException.unprocessable("VALIDATION_ERROR", "body", "Corpo ausente");
        }
        return dto(service.decidir(id, b.status(), b.justification(), b.version()));
    }

    @GetMapping("/{id}/ia")
    @PreAuthorize(VIEW)
    public IaDTO ia(@PathVariable UUID id) {
        Insight i = service.resumoIa(id);
        return new IaDTO(i.summary(), i.suggestions(), i.model(),
                i.generatedAt() == null ? null : i.generatedAt().toInstant(), i.cached());
    }

    // ------------------------------------------------------------ listas

    @GetMapping("/listas")
    @PreAuthorize(VIEW)
    public List<ListaDTO> listas() {
        return service.listas().stream().map(SancoesBffController::lista).toList();
    }

    @PostMapping("/listas")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(CREATE)
    public ListaDTO criarLista(@RequestBody ListaEntrada b) {
        return lista(service.criarLista(b));
    }

    @PutMapping("/listas/{id}")
    @PreAuthorize(EDIT)
    public ListaDTO atualizarLista(@PathVariable UUID id, @RequestBody ListaEntrada b) {
        return lista(service.atualizarLista(id, b));
    }

    @GetMapping("/listas/{id}/historico")
    @PreAuthorize(VIEW)
    public List<EventoDTO> historicoLista(@PathVariable UUID id) {
        return service.historicoLista(id).stream().map(SancoesBffController::evento).toList();
    }

    @PostMapping(value = "/listas/{id}/importar", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize(EDIT)
    public ImportacaoDTO importar(@PathVariable UUID id,
            @RequestParam(value = "file", required = false) MultipartFile file,
            @RequestParam(value = "confirmarParcial", defaultValue = "false") boolean confirmarParcial) {
        if (file == null || file.isEmpty()) {
            throw ComplianceException.unprocessable("VALIDATION_ERROR", "file", "Arquivo ausente ou vazio.");
        }
        try {
            return importacao(service.importar(id, file.getOriginalFilename(), file.getBytes(), confirmarParcial));
        } catch (IOException e) {
            throw ComplianceException.unprocessable("VALIDATION_ERROR", "file", "Falha ao ler o arquivo enviado.");
        }
    }

    @PostMapping("/listas/{id}/sincronizar")
    @PreAuthorize(EDIT)
    public ImportacaoDTO sincronizar(@PathVariable UUID id) {
        return importacao(service.sincronizarFonte(id));
    }

    // ------------------------------------------------------------ exportacao

    @GetMapping("/relatorio.csv")
    @PreAuthorize(EXPORT)
    public ResponseEntity<byte[]> csv(@RequestParam(required = false) String q,
            @RequestParam(required = false) UUID listaId, @RequestParam(required = false) String status,
            @RequestParam(required = false) String tipoEntidade) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename("sancoes.csv").build().toString())
                .contentType(MediaType.parseMediaType("text/csv; charset=UTF-8"))
                .body(service.csv(new Filtro(q, listaId, status, tipoEntidade)));
    }

    @GetMapping("/relatorio.pdf")
    @PreAuthorize(EXPORT)
    public ResponseEntity<byte[]> pdf(@RequestParam(required = false) String q,
            @RequestParam(required = false) UUID listaId, @RequestParam(required = false) String status,
            @RequestParam(required = false) String tipoEntidade) {
        Kpis k = service.kpis();
        List<List<String>> linhas = service.todas(new Filtro(q, listaId, status, tipoEntidade)).stream()
                .map(v -> List.of(v.entidadeNome(), nvl(v.entidadePais()), v.entidadeTipo(), nvl(v.listaNome()),
                        nvl(v.entradaNome()), Math.round(v.similaridade() * 100) + "%", v.status(),
                        v.verificadoEm().atZone(FUSO).format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm"))))
                .toList();
        UUID org = OrganizationContextHolder.current().organizationId().value();
        byte[] bytes = pdf.renderizar(new RelatorioTabelaPdfPort.Relatorio("San\u00e7\u00f5es \u2014 Screening",
                nvl(tenantNome.nome(org)), java.time.ZonedDateTime.now(FUSO)
                        .format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")), null,
                List.of("Entidades monitoradas: " + k.entidadesMonitoradas(),
                        "Matches encontrados: " + k.matchesEncontrados(), "Listas ativas: " + k.listasAtivas(),
                        k.semDadosMotivo() == null ? "Listas configuradas" : k.semDadosMotivo()),
                List.of(new RelatorioTabelaPdfPort.Secao("Resultados de Screening", List.of("Entidade", "Pa\u00eds",
                        "Tipo", "Lista", "Nome na lista", "Confian\u00e7a", "Status", "Verificado em"), linhas))));
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename("sancoes.pdf").build().toString())
                .contentType(MediaType.APPLICATION_PDF).body(bytes);
    }

    // ------------------------------------------------------------ mapeamento

    static VerificacaoDTO dto(Verificacao v) {
        return new VerificacaoDTO(v.id().toString(), v.entidadeNome(), v.entidadeDocumento(), v.entidadeTipo(),
                v.entidadePais(), str(v.listaId()), v.listaNome(), str(v.entradaId()), v.entradaNome(),
                v.entradaMotivo(), (int) Math.round(v.similaridade() * 100), v.status(), v.verificadoEm(),
                v.decididoPorNome(), v.decididoEm(), v.justificativa(), str(v.screeningId()), v.version());
    }

    private static ListaDTO lista(SancoesPort.Lista l) {
        return new ListaDTO(l.id().toString(), l.codigo(), l.nome(), l.origem(), l.fonteUrl(), l.ultimaAtualizacao(),
                l.ativa(), l.totalEntradas(), l.version());
    }

    private static EventoDTO evento(SancoesPort.Evento e) {
        return new EventoDTO(e.id().toString(), e.evento(), e.origem(), e.numeroEntradas(), e.hashArquivo(),
                e.usuarioNome(), e.ocorridoEm());
    }

    private static ImportacaoDTO importacao(Importacao i) {
        return new ImportacaoDTO(i.importadas(), i.rejeitadas(), i.linhasRejeitadas().stream()
                .map(r -> new LinhaRejeitadaDTO(r.numeroLinha(), r.motivo())).toList(), i.duplicadasFundidas(),
                i.aplicada());
    }

    private static String str(Object o) {
        return o == null ? null : o.toString();
    }

    private static String nvl(String s) {
        return s == null ? "" : s;
    }
}
