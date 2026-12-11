package com.eip.modules.bi.adapter.in.bff;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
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
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.eip.modules.bi.application.GeradorDashboardService;
import com.eip.modules.bi.application.MeusDashboardsService;
import com.eip.modules.bi.application.MeusDashboardsService.Entrada;
import com.eip.modules.bi.application.MeusDashboardsService.Item;
import com.eip.modules.bi.application.MeusDashboardsService.Kpis;
import com.eip.modules.bi.domain.model.Metrica;
import com.eip.modules.bi.domain.model.WidgetDado;
import com.eip.modules.bi.domain.port.in.ConsultarMetricasUseCase;
import com.eip.modules.bi.domain.port.out.MeusDashboardsPort.DashboardLinha;

import lombok.RequiredArgsConstructor;

/**
 * Criar Dashboard Personalizado / Meus Dashboards (docs/dashboards-contract.md): catalogo de metricas, CRUD por
 * Tenant, dados reais dos widgets, compartilhamento, CSV e gerador por IA com exemplos didaticos.
 */
@RestController
@RequestMapping("/bff/bi")
@RequiredArgsConstructor
public class MeusDashboardsBffController {

    static final String VIEW = "@rbac.can('dashboards/meus','view')";
    static final String CREATE = "@rbac.can('dashboards/criar','create')";
    static final String EDIT = "@rbac.can('dashboards/meus','edit')";
    static final String DELETE = "@rbac.can('dashboards/meus','delete')";
    static final String EXPORT = "@rbac.can('dashboards/meus','export')";

    private final MeusDashboardsService service;
    private final GeradorDashboardService gerador;
    private final ConsultarMetricasUseCase catalogo;

    public record MetricaDTO(String metricCode, String grupo, String rotulo, String unidade,
            List<String> tiposCompativeis, List<String> parametros, boolean semFonteReal) {
    }

    public record WidgetDTO(String id, String tipo, String titulo, String metricCode, int posicao, int largura,
            Map<String, String> parametros) {
    }

    public record DashboardDTO(String id, String name, String description, int colunas, boolean compartilhado,
            boolean meu, String donoNome, List<WidgetDTO> widgets, long version, Instant createdAt, Instant updatedAt,
            String permissao, Instant compartilhadoEm, boolean podeEditar) {
    }

    public record KpisDTO(int totalDashboards, int totalWidgets, int compartilhados, Instant ultimoUpdate) {
    }

    public record PontoDTO(String label, BigDecimal valor) {
    }

    public record WidgetDadoDTO(String widgetId, BigDecimal valor, BigDecimal variacaoPercentual, List<PontoDTO> serie,
            String semDados) {
    }

    public record PreviewDTO(String metricCode, Map<String, String> parametros) {
    }

    public record GerarDTO(String prompt) {
    }

    @GetMapping("/metricas")
    @PreAuthorize(VIEW)
    public List<MetricaDTO> metricas() {
        return catalogo.listar().stream().map(MeusDashboardsBffController::metrica).toList();
    }

    @GetMapping("/meus-dashboards")
    @PreAuthorize(VIEW)
    public List<DashboardDTO> listar() {
        return service.listar().stream().map(MeusDashboardsBffController::dto).toList();
    }

    @GetMapping("/dashboards-compartilhados")
    @PreAuthorize("@rbac.can('dashboards/compartilhados','view')")
    public List<DashboardDTO> compartilhados() {
        return service.compartilhadosComigo().stream().map(MeusDashboardsBffController::dto).toList();
    }

    @PostMapping("/meus-dashboards/{id}/descompartilhar")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize(VIEW)
    public void descompartilhar(@PathVariable UUID id) {
        service.descompartilhar(id);
    }

    @GetMapping("/meus-dashboards/kpis")
    @PreAuthorize(VIEW)
    public KpisDTO kpis() {
        Kpis k = service.kpis();
        return new KpisDTO(k.totalDashboards(), k.totalWidgets(), k.compartilhados(), k.ultimoUpdate());
    }

    @GetMapping("/meus-dashboards/{id}")
    @PreAuthorize(VIEW)
    public DashboardDTO porId(@PathVariable UUID id) {
        return dto(service.porId(id));
    }

    @PostMapping("/meus-dashboards")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(CREATE)
    public DashboardDTO criar(@RequestBody Entrada body) {
        return dto(service.criar(body));
    }

    @PutMapping("/meus-dashboards/{id}")
    @PreAuthorize(EDIT)
    public DashboardDTO atualizar(@PathVariable UUID id, @RequestBody Entrada body) {
        return dto(service.atualizar(id, body));
    }

    @PostMapping("/meus-dashboards/{id}/duplicar")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(CREATE)
    public DashboardDTO duplicar(@PathVariable UUID id) {
        return dto(service.duplicar(id));
    }

    @DeleteMapping("/meus-dashboards/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize(DELETE)
    public void remover(@PathVariable UUID id) {
        service.remover(id);
    }

    @GetMapping("/meus-dashboards/{id}/dados")
    @PreAuthorize(VIEW)
    public List<WidgetDadoDTO> dados(@PathVariable UUID id) {
        return service.dados(id).entrySet().stream().map(e -> dado(e.getKey().toString(), e.getValue())).toList();
    }

    @PostMapping("/metricas/preview")
    @PreAuthorize(VIEW)
    public WidgetDadoDTO preview(@RequestBody PreviewDTO body) {
        return dado(null, service.preview(body == null ? null : body.metricCode(),
                body == null || body.parametros() == null ? Map.of() : body.parametros()));
    }

    @GetMapping("/meus-dashboards/relatorio.csv")
    @PreAuthorize(EXPORT)
    public ResponseEntity<byte[]> csv() {
        StringBuilder sb = new StringBuilder("\uFEFFNome;Descri\u00e7\u00e3o;Widgets;Colunas;Compartilhado;Atualizado em\r\n");
        for (Item i : service.listar()) {
            DashboardLinha d = i.linha();
            sb.append(esc(d.nome())).append(';').append(esc(d.descricao())).append(';').append(d.widgets().size())
                    .append(';').append(d.colunas()).append(';').append(d.compartilhado() ? "Sim" : "N\u00e3o").append(';')
                    .append(d.atualizadoEm()).append("\r\n");
        }
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename("meus-dashboards.csv").build().toString())
                .contentType(MediaType.parseMediaType("text/csv; charset=UTF-8"))
                .body(sb.toString().getBytes(StandardCharsets.UTF_8));
    }

    // ------------------------------------------------------------ gerador por IA

    @GetMapping("/ia/dashboards/exemplos")
    @PreAuthorize(VIEW)
    public List<GeradorDashboardService.Exemplo> exemplos() {
        return gerador.exemplos();
    }

    @PostMapping("/ia/dashboards/gerar")
    @PreAuthorize(CREATE)
    public GeradorDashboardService.Rascunho gerar(@RequestBody GerarDTO body) {
        return gerador.gerar(body == null ? null : body.prompt());
    }

    // ------------------------------------------------------------ mapeamento

    private static MetricaDTO metrica(Metrica m) {
        return new MetricaDTO(m.codigo(), m.grupo().name(), m.rotulo(), m.unidade(),
                m.tiposCompativeis().stream().map(Enum::name).toList(),
                m.parametros().stream().map(p -> p.chave()).toList(), m.semFonteReal());
    }

    private static DashboardDTO dto(Item i) {
        DashboardLinha d = i.linha();
        return new DashboardDTO(d.id().toString(), d.nome(), d.descricao(), d.colunas(), d.compartilhado(), i.meu(),
                d.donoNome(), d.widgets().stream().map(w -> new WidgetDTO(w.id().toString(), w.tipo(), w.titulo(),
                        w.metricCode(), w.posicao(), w.largura(), w.parametros())).toList(),
                d.version(), d.criadoEm(), d.atualizadoEm(), d.permissao(), d.compartilhadoEm(), i.podeEditar());
    }

    private static WidgetDadoDTO dado(String id, WidgetDado d) {
        return new WidgetDadoDTO(id, d.valor(), d.variacaoPercentual(),
                d.serie().stream().map(p -> new PontoDTO(p.rotulo(), p.valor())).toList(), d.semDados());
    }

    private static String esc(String v) {
        if (v == null) {
            return "";
        }
        String s = !v.isEmpty() && "=+-@\t\r".indexOf(v.charAt(0)) >= 0 ? "'" + v : v;
        return s.contains(";") || s.contains("\"") || s.contains("\n") ? "\"" + s.replace("\"", "\"\"") + "\"" : s;
    }
}
