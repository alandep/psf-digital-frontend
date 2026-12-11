package com.eip.modules.compliance.adapter.in.bff;

import java.io.IOException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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
import com.eip.modules.compliance.application.RegulamentacaoApplicationService;
import com.eip.modules.compliance.application.RegulamentacaoApplicationService.Detalhe;
import com.eip.modules.compliance.application.RegulamentacaoApplicationService.Entrada;
import com.eip.modules.compliance.application.RegulamentacaoApplicationService.Filtro;
import com.eip.modules.compliance.application.RegulamentacaoApplicationService.Item;
import com.eip.modules.compliance.application.RegulamentacaoApplicationService.LinhaMatrizView;
import com.eip.modules.compliance.application.RegulamentacaoApplicationService.Pagina;
import com.eip.modules.compliance.application.RegulamentacaoApplicationService.PaginaMatriz;
import com.eip.modules.compliance.application.RegulamentacaoArquivoService;
import com.eip.modules.compliance.application.RegulamentacaoArquivoService.OcrView;
import com.eip.modules.compliance.application.RegulamentacaoArquivoService.Rascunho;
import com.eip.modules.compliance.domain.model.ComplianceException;
import com.eip.modules.compliance.domain.model.Criticidade;
import com.eip.modules.compliance.domain.model.RegulamentacaoCategoria;
import com.eip.modules.compliance.domain.model.RegulamentacaoStatus;
import com.eip.modules.compliance.domain.model.RegulamentacaoTipo;
import com.eip.modules.compliance.domain.port.out.RegulamentacaoPort;
import com.eip.modules.compliance.domain.port.out.RegulamentacaoPort.Arquivo;
import com.eip.modules.compliance.domain.port.out.RegulamentacaoPort.Linha;
import com.eip.modules.compliance.domain.port.out.RelatorioTabelaPdfPort;
import com.eip.modules.compliance.domain.port.out.TenantNomePort;
import com.eip.modules.compliance.domain.regulamentacao.MotorRegulatorio.Kpis;
import com.eip.modules.compliance.domain.regulamentacao.MotorRegulatorio.RegistroAfetado;
import com.eip.modules.compliance.domain.regulamentacao.MotorRegulatorio.ResultadoImpacto;
import com.eip.platform.tenant.OrganizationContextHolder;

import lombok.RequiredArgsConstructor;

/**
 * Tela Regulamentacoes (docs/regulamentacoes-contract.md): KPIs, lista, detalhe, cadastro, edicao, Analisar
 * Impacto, Matriz_Pais_Produto, anexos, Preencher com IA (OCR), resumo de IA e PDF. RBAC por
 * {@code compliance/regulamentacoes}; identificador de outro Tenant responde 404.
 */
@RestController
@RequestMapping("/bff/compliance/regulamentacoes")
@RequiredArgsConstructor
public class RegulamentacoesBffController {

    static final String VIEW = "@rbac.can('compliance/regulamentacoes','view')";
    static final String CREATE = "@rbac.can('compliance/regulamentacoes','create')";
    static final String EDIT = "@rbac.can('compliance/regulamentacoes','edit')";
    static final String EXPORT = "@rbac.can('compliance/regulamentacoes','export')";

    private static final ZoneId FUSO = ZoneId.of("America/Sao_Paulo");
    private static final DateTimeFormatter BR = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final RegulamentacaoApplicationService service;
    private final RegulamentacaoArquivoService arquivos;
    private final RelatorioTabelaPdfPort pdf;
    private final TenantNomePort tenantNome;

    // ------------------------------------------------------------ DTOs (camelCase)

    public record RegulamentacaoDTO(String id, String numeroOficial, String titulo, String descricao,
            String paisCodigo, String paisNome, String orgaoReguladorId, String orgaoSigla, String orgaoNome,
            String categoria, String tipo, String status, String statusEfetivo, String criticidade,
            LocalDate dataPublicacao, LocalDate vigenciaInicio, LocalDate vigenciaFim, List<String> produtosAfetados,
            List<String> ncmAfetados, String fonteOficial, String urlOficial, int scoreRisco,
            long operacoesAfetadas, long version) {
    }

    public record PaginaDTO(List<RegulamentacaoDTO> items, long total, int page, int size) {
    }

    public record KpisDTO(long regulamentacoesAtivas, long alteracoesRecentes, long operacoesImpactadas,
            long naoConformidades, long riscosCriticos, long obrigacoesProxVencimento, long paisesMonitorados,
            long produtosComPendencias) {
    }

    public record RegistroAfetadoDTO(String id, String rotulo) {
    }

    public record SemDadosDTO(String campo, String motivo) {
    }

    public record ImpactoDTO(List<RegistroAfetadoDTO> exportacoesAfetadas, List<RegistroAfetadoDTO> embarquesAfetados,
            List<RegistroAfetadoDTO> licencasAfetadas, List<RegistroAfetadoDTO> certificadosAfetados,
            long exigenciasNaoCobertas, Double custoEstimado, String prazoAdaptacao, Map<String, String> semDados,
            String mensagem) {
    }

    public record EventoDTO(String id, String evento, String campo, String valorAnterior, String valorNovo,
            String usuarioNome, Instant ocorridoEm) {
    }

    public record ArquivoDTO(String id, String nome, String contentType, long tamanhoBytes, String ocrStatus,
            Instant enviadoEm) {
    }

    public record DetalheDTO(RegulamentacaoDTO regulamentacao, List<EventoDTO> historico, List<ArquivoDTO> arquivos,
            ImpactoDTO impacto) {
    }

    public record ReferenciaDTO(String kind, String id, String rotulo) {
    }

    public record MatrizLinhaDTO(String paisCodigo, String pais, String produtoId, String produto, String permitido,
            long certificados, long licencas, String risco, String compliance, String semDados,
            List<ReferenciaDTO> referencias) {
    }

    public record MatrizPaginaDTO(List<MatrizLinhaDTO> items, long total, int page, int size) {
    }

    public record OpcaoDTO(String value, String label) {
    }

    public record OpcoesDTO(List<OpcaoDTO> categorias, List<OpcaoDTO> tipos, List<OpcaoDTO> status,
            List<OpcaoDTO> criticidades) {
    }

    /** Arquivo enviado em Preencher com IA, para vinculo no cadastro. */
    public record RascunhoDTO(String id, String nome, String contentType, long tamanhoBytes) {
    }

    /** Corpo de POST e PUT; nomes iguais aos campos de erro do envelope 422. */
    public record EntradaDTO(String officialNumber, String title, String description, String country,
            String regulatoryBodyId, String category, String regulationType, String status, String criticality,
            LocalDate publicationDate, LocalDate effectiveStartDate, LocalDate effectiveEndDate,
            String officialSource, String officialUrl, List<String> affectedProducts, List<String> affectedNcms,
            RascunhoDTO attachment, Long version) {
    }

    public record SugestaoDTO(String field, String readText, String value, String warning) {
    }

    public record OcrDTO(String ocrStatus, int score, boolean needsReview, List<String> messages,
            List<SugestaoDTO> suggestions, RascunhoDTO attachment) {
    }

    public record DownloadDTO(String url, Instant expiresAt) {
    }

    public record IaDTO(String summary, List<String> suggestions, String model, Instant generatedAt, boolean cached) {
    }

    // ------------------------------------------------------------ consultas

    @GetMapping
    @PreAuthorize(VIEW)
    public PaginaDTO listar(@RequestParam(required = false) String q,
            @RequestParam(required = false) String categoria, @RequestParam(required = false) String tipo,
            @RequestParam(required = false) String status, @RequestParam(required = false) String pais,
            @RequestParam(required = false) UUID produtoId, @RequestParam(required = false) String criticidade,
            @RequestParam(required = false) Integer page, @RequestParam(required = false) Integer size) {
        Pagina p = service.listar(new Filtro(q, categoria, tipo, status, pais, produtoId, criticidade), page, size);
        return new PaginaDTO(p.itens().stream().map(RegulamentacoesBffController::dto).toList(), p.total(), p.page(),
                p.size());
    }

    @GetMapping("/kpis")
    @PreAuthorize(VIEW)
    public KpisDTO kpis() {
        Kpis k = service.kpis();
        return new KpisDTO(k.regulamentacoesAtivas(), k.alteracoesRecentes(), k.operacoesImpactadas(),
                k.naoConformidades(), k.riscosCriticos(), k.obrigacoesProxVencimento(), k.paisesMonitorados(),
                k.produtosComPendencias());
    }

    @GetMapping("/opcoes")
    @PreAuthorize(VIEW)
    public OpcoesDTO opcoes() {
        List<OpcaoDTO> cat = new ArrayList<>();
        for (RegulamentacaoCategoria c : RegulamentacaoCategoria.values()) {
            cat.add(new OpcaoDTO(c.name(), RegulamentacaoLabels.categoria(c.name())));
        }
        List<OpcaoDTO> tipos = new ArrayList<>();
        for (RegulamentacaoTipo t : RegulamentacaoTipo.values()) {
            tipos.add(new OpcaoDTO(t.name(), RegulamentacaoLabels.tipo(t.name())));
        }
        List<OpcaoDTO> st = new ArrayList<>();
        for (RegulamentacaoStatus s : RegulamentacaoStatus.values()) {
            st.add(new OpcaoDTO(s.name(), RegulamentacaoLabels.status(s.name())));
        }
        List<OpcaoDTO> cr = new ArrayList<>();
        for (Criticidade c : Criticidade.values()) {
            cr.add(new OpcaoDTO(c.name(), RegulamentacaoLabels.criticidade(c.name())));
        }
        return new OpcoesDTO(cat, tipos, st, cr);
    }

    public record ProdutoOpcaoDTO(String id, String nome, String ncm) {
    }

    @GetMapping("/opcoes/produtos")
    @PreAuthorize(VIEW)
    public List<ProdutoOpcaoDTO> produtos() {
        return service.produtos().stream().map(p -> new ProdutoOpcaoDTO(p.id().toString(), p.nome(), p.ncm())).toList();
    }

    @GetMapping("/matriz")
    @PreAuthorize(VIEW)
    public MatrizPaginaDTO matriz(@RequestParam(required = false) String pais,
            @RequestParam(required = false) UUID produtoId, @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        PaginaMatriz p = service.matriz(pais, produtoId, page, size);
        return new MatrizPaginaDTO(p.itens().stream().map(RegulamentacoesBffController::matrizDto).toList(),
                p.total(), p.page(), p.size());
    }

    @GetMapping("/{id}")
    @PreAuthorize(VIEW)
    public DetalheDTO detalhe(@PathVariable UUID id) {
        Detalhe d = service.detalhe(id);
        return new DetalheDTO(dto(d.item()), d.historico().stream().map(RegulamentacoesBffController::evento).toList(),
                d.arquivos().stream().map(RegulamentacoesBffController::arquivo).toList(), impacto(d.impacto()));
    }

    // ------------------------------------------------------------ gravacao

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(CREATE)
    public DetalheDTO criar(@RequestBody EntradaDTO body) {
        Linha l = service.criar(entrada(body));
        if (body.attachment() != null && body.attachment().id() != null) {
            arquivos.vincularRascunho(l.id(), rascunho(body.attachment()));
        }
        return detalhe(l.id());
    }

    @PutMapping("/{id}")
    @PreAuthorize(EDIT)
    public DetalheDTO atualizar(@PathVariable UUID id, @RequestBody EntradaDTO body) {
        service.atualizar(id, entrada(body));
        return detalhe(id);
    }

    /** Analisar Impacto: de uma regulamentacao ({@code id}) ou consolidado das ativas (sem {@code id}). */
    @PostMapping("/analisar-impacto")
    @PreAuthorize(VIEW)
    public ImpactoDTO analisarImpacto(@RequestParam(required = false) UUID id) {
        return impacto(service.analisarImpacto(id));
    }

    // ------------------------------------------------------------ OCR, anexos e IA

    /** Preencher com IA: envia o documento, executa o OCR e devolve sugestoes para o formulario (nada e gravado). */
    @PostMapping(value = "/ocr", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize(CREATE)
    public OcrDTO preencherComIa(@RequestParam(value = "file", required = false) MultipartFile file) {
        return ocr(arquivos.preencherComIa(nome(file), bytes(file)));
    }

    @GetMapping("/{id}/arquivos")
    @PreAuthorize(VIEW)
    public List<ArquivoDTO> listarArquivos(@PathVariable UUID id) {
        return arquivos.listar(id).stream().map(RegulamentacoesBffController::arquivo).toList();
    }

    @PostMapping(value = "/{id}/arquivos", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(EDIT)
    public ArquivoDTO anexar(@PathVariable UUID id,
            @RequestParam(value = "file", required = false) MultipartFile file) {
        return arquivo(arquivos.anexar(id, nome(file), bytes(file)));
    }

    @GetMapping("/{id}/arquivos/{arquivoId}/download")
    @PreAuthorize(VIEW)
    public DownloadDTO download(@PathVariable UUID id, @PathVariable UUID arquivoId) {
        RegulamentacaoArquivoService.Download d = arquivos.download(id, arquivoId);
        return new DownloadDTO(d.url(), d.expiresAt());
    }

    @PostMapping("/{id}/arquivos/{arquivoId}/ocr")
    @PreAuthorize(EDIT)
    public OcrDTO ocrAnexo(@PathVariable UUID id, @PathVariable UUID arquivoId) {
        return ocr(arquivos.extrairAnexo(id, arquivoId));
    }

    @GetMapping("/{id}/ia")
    @PreAuthorize(VIEW)
    public IaDTO ia(@PathVariable UUID id) {
        Insight i = arquivos.resumoIa(id);
        return new IaDTO(i.summary(), i.suggestions(), i.model(),
                i.generatedAt() == null ? null : i.generatedAt().toInstant(), i.cached());
    }

    // ------------------------------------------------------------ PDF

    @GetMapping("/relatorio.pdf")
    @PreAuthorize(EXPORT)
    public ResponseEntity<byte[]> relatorio(@RequestParam(required = false) String q,
            @RequestParam(required = false) String categoria, @RequestParam(required = false) String tipo,
            @RequestParam(required = false) String status, @RequestParam(required = false) String pais,
            @RequestParam(required = false) UUID produtoId, @RequestParam(required = false) String criticidade) {
        Pagina p = service.listar(new Filtro(q, categoria, tipo, status, pais, produtoId, criticidade), 0, 100_000);
        Kpis k = service.kpis();
        PaginaMatriz m = service.matriz(pais, produtoId, 0, 100_000);
        List<String> ind = List.of("Regulamenta\u00e7\u00f5es ativas: " + k.regulamentacoesAtivas(),
                "Altera\u00e7\u00f5es recentes (30 dias): " + k.alteracoesRecentes(),
                "Opera\u00e7\u00f5es impactadas: " + k.operacoesImpactadas(),
                "N\u00e3o conformidades: " + k.naoConformidades(), "Riscos cr\u00edticos: " + k.riscosCriticos(),
                "Obriga\u00e7\u00f5es pr\u00f3x. vencimento: " + k.obrigacoesProxVencimento(),
                "Pa\u00edses monitorados: " + k.paisesMonitorados(),
                "Produtos com pend\u00eancias: " + k.produtosComPendencias());
        List<List<String>> linhas = p.itens().stream().map(i -> List.of(i.linha().numeroOficial(), i.linha().titulo(),
                nvl(i.linha().paisNome(), i.linha().paisCodigo()), nvl(i.linha().orgaoSigla(), ""),
                RegulamentacaoLabels.categoria(i.linha().categoria()),
                RegulamentacaoLabels.criticidade(i.linha().criticidade()),
                RegulamentacaoLabels.status(i.statusEfetivo().name()), data(i.linha().vigenciaInicio()),
                data(i.linha().vigenciaFim()), String.valueOf(i.scoreRisco()), String.valueOf(i.operacoesAfetadas())))
                .toList();
        List<List<String>> matriz = m.itens().stream().map(x -> List.of(nvl(x.produtoNome(), ""),
                nvl(x.paisNome(), x.paisCodigo()), nvl(x.calculo().permitido(), "Sem dados"),
                String.valueOf(x.calculo().certificados()), String.valueOf(x.calculo().licencas()),
                x.calculo().risco() == null ? "Sem dados" : RegulamentacaoLabels.criticidade(x.calculo().risco().name()),
                nvl(x.calculo().compliance(), "Sem dados"))).toList();
        UUID org = OrganizationContextHolder.current().organizationId().value();
        byte[] bytes = pdf.renderizar(new RelatorioTabelaPdfPort.Relatorio("Regulamenta\u00e7\u00f5es",
                nvl(tenantNome.nome(org), ""), java.time.ZonedDateTime.now(FUSO)
                        .format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")),
                filtros(q, categoria, tipo, status, pais, criticidade), ind, List.of(
                        new RelatorioTabelaPdfPort.Secao("Regulamenta\u00e7\u00f5es", List.of("N\u00famero", "T\u00edtulo",
                                "Pa\u00eds", "\u00d3rg\u00e3o", "Categoria", "Criticidade", "Status", "In\u00edcio", "Fim",
                                "Score", "Opera\u00e7\u00f5es"), linhas),
                        new RelatorioTabelaPdfPort.Secao("Matriz Pa\u00eds \u00d7 Produto", List.of("Produto", "Pa\u00eds",
                                "Permitido", "Certificados", "Licen\u00e7as", "Risco", "Compliance"), matriz))));
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename("regulamentacoes.pdf").build().toString())
                .contentType(MediaType.APPLICATION_PDF).body(bytes);
    }

    // ------------------------------------------------------------ mapeamento

    private static RegulamentacaoDTO dto(Item i) {
        Linha l = i.linha();
        return new RegulamentacaoDTO(l.id().toString(), l.numeroOficial(), l.titulo(), l.descricao(), l.paisCodigo(),
                l.paisNome(), str(l.orgaoId()), l.orgaoSigla(), l.orgaoNome(), l.categoria(), l.tipo(), l.status(),
                i.statusEfetivo().name(), l.criticidade(), l.dataPublicacao(), l.vigenciaInicio(), l.vigenciaFim(),
                l.produtos().stream().map(UUID::toString).toList(), l.ncms(), l.fonteOficial(), l.urlOficial(),
                i.scoreRisco(), i.operacoesAfetadas(), l.version());
    }

    private static ImpactoDTO impacto(ResultadoImpacto r) {
        Map<String, String> semDados = new LinkedHashMap<>();
        if (r.custoEstimado().semDados()) {
            semDados.put("custoEstimado", r.custoEstimado().motivo());
        }
        if (r.prazoAdaptacao().semDados()) {
            semDados.put("prazoAdaptacao", r.prazoAdaptacao().motivo());
        }
        return new ImpactoDTO(afetados(r.exportacoesAfetadas()), afetados(r.embarquesAfetados()),
                afetados(r.licencasAfetadas()), afetados(r.certificadosAfetados()),
                r.exigencias().stream().filter(e -> !e.coberta()).count(),
                r.custoEstimado().valor() == null ? null : r.custoEstimado().valor().doubleValue(),
                r.prazoAdaptacao().valor(), semDados, r.mensagem());
    }

    private static List<RegistroAfetadoDTO> afetados(List<RegistroAfetado> l) {
        return l.stream().map(a -> new RegistroAfetadoDTO(a.id(), a.rotulo())).toList();
    }

    private static MatrizLinhaDTO matrizDto(LinhaMatrizView v) {
        return new MatrizLinhaDTO(v.paisCodigo(), v.paisNome(), str(v.produtoId()), v.produtoNome(),
                v.calculo().permitido(), v.calculo().certificados(), v.calculo().licencas(),
                v.calculo().risco() == null ? null : v.calculo().risco().name(), v.calculo().compliance(),
                v.calculo().semDados(),
                v.referencias().stream().map(r -> new ReferenciaDTO(r.kind(), r.id(), r.rotulo())).toList());
    }

    private static EventoDTO evento(RegulamentacaoPort.Evento e) {
        return new EventoDTO(e.id().toString(), e.evento(), e.campo(), e.valorAnterior(), e.valorNovo(),
                e.usuarioNome(), e.ocorridoEm());
    }

    private static ArquivoDTO arquivo(Arquivo a) {
        return new ArquivoDTO(a.id().toString(), a.nome(), a.contentType(), a.tamanhoBytes(), a.ocrStatus(),
                a.enviadoEm());
    }

    private static OcrDTO ocr(OcrView v) {
        return new OcrDTO(v.ocrStatus(), v.score(), v.needsReview(), v.mensagens(),
                v.sugestoes().stream().map(s -> new SugestaoDTO(s.campo(), s.textoLido(), s.valor(), s.aviso()))
                        .toList(),
                v.rascunho() == null ? null : new RascunhoDTO(v.rascunho().id().toString(), v.rascunho().nome(),
                        v.rascunho().contentType(), v.rascunho().tamanhoBytes()));
    }

    private static Entrada entrada(EntradaDTO b) {
        if (b == null) {
            throw ComplianceException.unprocessable("VALIDATION_ERROR", "body", "Corpo da requisi\u00e7\u00e3o ausente");
        }
        return new Entrada(b.officialNumber(), b.title(), b.description(), b.country(), uuid(b.regulatoryBodyId(),
                "regulatoryBodyId"), b.category(), b.regulationType(), b.status(), b.criticality(),
                b.publicationDate(), b.effectiveStartDate(), b.effectiveEndDate(), b.officialSource(), b.officialUrl(),
                b.affectedProducts() == null ? List.of()
                        : b.affectedProducts().stream().map(x -> uuid(x, "affectedProducts")).toList(),
                b.affectedNcms(), b.version());
    }

    private static Rascunho rascunho(RascunhoDTO r) {
        return new Rascunho(uuid(r.id(), "attachment"), r.nome(), r.contentType(), r.tamanhoBytes());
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

    private static byte[] bytes(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw ComplianceException.unprocessable("VALIDATION_ERROR", "file", "Arquivo ausente ou vazio.");
        }
        try {
            return file.getBytes();
        } catch (IOException e) {
            throw ComplianceException.unprocessable("VALIDATION_ERROR", "file", "Falha ao ler o arquivo enviado.");
        }
    }

    private static String nome(MultipartFile file) {
        return file == null ? null : file.getOriginalFilename();
    }

    private static String filtros(String... v) {
        StringBuilder sb = new StringBuilder();
        for (String s : v) {
            if (s != null && !s.isBlank()) {
                sb.append(sb.length() == 0 ? "" : ", ").append(s);
            }
        }
        return sb.length() == 0 ? "Nenhum" : sb.toString();
    }

    private static String data(LocalDate d) {
        return d == null ? "\u2014" : d.format(BR);
    }

    private static String nvl(String a, String b) {
        return a == null || a.isBlank() ? b : a;
    }

    private static String str(Object o) {
        return o == null ? null : o.toString();
    }
}
