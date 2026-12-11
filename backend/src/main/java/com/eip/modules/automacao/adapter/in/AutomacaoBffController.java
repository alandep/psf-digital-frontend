package com.eip.modules.automacao.adapter.in;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.eip.modules.automacao.application.AutomacaoExecutor;
import com.eip.modules.automacao.application.AutomacaoService;
import com.eip.modules.automacao.application.AutomacaoService.Entrada;
import com.eip.modules.automacao.application.AutomacaoService.View;
import com.eip.modules.automacao.domain.AutomacaoPort.Alvo;
import com.eip.modules.automacao.domain.AutomacaoPort.Execucao;
import com.eip.modules.automacao.domain.CatalogoAutomacao;
import com.eip.modules.automacao.domain.CatalogoAutomacao.Condicao;

import lombok.RequiredArgsConstructor;

/**
 * Automacao (docs/automacao-contract.md): catalogo, regras, simulacao, execucao manual, historico, CSV e gerador por
 * IA. RBAC {@code automacao/regras-ativas}, {@code automacao/criar-regra} e {@code automacao/historico}.
 */
@RestController
@RequestMapping("/bff/automacao")
@RequiredArgsConstructor
public class AutomacaoBffController {

    static final String VIEW = "@rbac.can('automacao/regras-ativas','view')";
    static final String CREATE = "@rbac.can('automacao/criar-regra','create')";
    static final String EDIT = "@rbac.can('automacao/regras-ativas','edit')";
    static final String DELETE = "@rbac.can('automacao/regras-ativas','delete')";
    static final String HIST = "@rbac.can('automacao/historico','view')";
    static final String EXPORT = "@rbac.can('automacao/historico','export')";
    private static final ZoneId FUSO = ZoneId.of("America/Sao_Paulo");

    private final AutomacaoService service;

    public record RegraDTO(String id, String nome, String descricao, String categoria, String prioridade, String status,
            CatalogoAutomacao.ConfigGatilho gatilho, Condicao condicao, List<CatalogoAutomacao.Acao> acoes,
            String gatilhoTexto, String condicaoTexto, String acoesTexto, Instant ultimaExecucao, Instant proximaExecucao,
            long totalExecucoes, Double taxaSucesso, int falhasConsecutivas, boolean webhookConfigurado, long version,
            String criadoPorNome, Instant createdAt) {
    }

    public record SalvaDTO(RegraDTO regra, String webhookToken, String webhookUrl) {
    }

    public record CatalogoDTO(List<CatalogoAutomacao.Fato> fatos, List<String> categorias, List<String> prioridades) {
    }

    public record PaginaDTO(List<Execucao> items, long total, int page, int size) {
    }

    public record StatusDTO(String status) {
    }

    public record GerarDTO(String prompt) {
    }

    @GetMapping("/catalogo")
    @PreAuthorize(VIEW)
    public CatalogoDTO catalogo() {
        return new CatalogoDTO(CatalogoAutomacao.FATOS, CatalogoAutomacao.CATEGORIAS, CatalogoAutomacao.PRIORIDADES);
    }

    @GetMapping("/regras")
    @PreAuthorize(VIEW)
    public List<RegraDTO> listar(@RequestParam(required = false) String q, @RequestParam(required = false) String categoria,
            @RequestParam(required = false) String gatilho, @RequestParam(required = false) String status) {
        return service.listar(q, categoria, gatilho, status).stream().map(AutomacaoBffController::dto).toList();
    }

    @GetMapping("/regras/kpis")
    @PreAuthorize(VIEW)
    public AutomacaoService.Kpis kpis() {
        return service.kpis();
    }

    @GetMapping("/regras/{id}")
    @PreAuthorize(VIEW)
    public RegraDTO porId(@PathVariable UUID id) {
        return dto(service.porId(id));
    }

    @PostMapping("/regras")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(CREATE)
    public SalvaDTO criar(@RequestBody Entrada body) {
        return salva(service.criar(body));
    }

    @PutMapping("/regras/{id}")
    @PreAuthorize(EDIT)
    public SalvaDTO atualizar(@PathVariable UUID id, @RequestBody Entrada body) {
        return salva(service.atualizar(id, body));
    }

    @PostMapping("/regras/{id}/status")
    @PreAuthorize(EDIT)
    public RegraDTO status(@PathVariable UUID id, @RequestBody StatusDTO body) {
        return dto(service.definirStatus(id, body == null ? null : body.status()));
    }

    @PostMapping("/regras/{id}/webhook-token")
    @PreAuthorize(EDIT)
    public Map<String, String> token(@PathVariable UUID id) {
        String t = service.novoTokenWebhook(id);
        return Map.of("webhookToken", t, "webhookUrl", "/webhooks/automacao/" + id);
    }

    @PostMapping("/regras/{id}/executar")
    @PreAuthorize(EDIT)
    public AutomacaoExecutor.Resultado executar(@PathVariable UUID id) {
        return service.executarAgora(id);
    }

    @DeleteMapping("/regras/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize(DELETE)
    public void remover(@PathVariable UUID id) {
        service.remover(id);
    }

    @PostMapping("/simular")
    @PreAuthorize(VIEW)
    public List<Alvo> simular(@RequestBody Condicao body) {
        return service.simular(body);
    }

    @GetMapping("/exemplos")
    @PreAuthorize(VIEW)
    public List<AutomacaoService.Exemplo> exemplos() {
        return service.exemplos();
    }

    @PostMapping("/ia/gerar")
    @PreAuthorize(CREATE)
    public AutomacaoService.Rascunho gerar(@RequestBody GerarDTO body) {
        return service.gerar(body == null ? null : body.prompt());
    }

    // ------------------------------------------------------------ historico

    @GetMapping("/execucoes")
    @PreAuthorize(HIST)
    public PaginaDTO execucoes(@RequestParam(required = false) UUID regraId, @RequestParam(required = false) String status,
            @RequestParam(required = false) Integer dias, @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        AutomacaoService.Pagina p = service.historico(regraId, status, desde(dias), page, size);
        return new PaginaDTO(p.itens(), p.total(), p.page(), p.size());
    }

    @GetMapping("/execucoes/kpis")
    @PreAuthorize(HIST)
    public AutomacaoService.HistoricoKpis historicoKpis(@RequestParam(required = false) Integer dias) {
        return service.historicoKpis(desde(dias));
    }

    @GetMapping("/execucoes.csv")
    @PreAuthorize(EXPORT)
    public ResponseEntity<byte[]> csv(@RequestParam(required = false) UUID regraId, @RequestParam(required = false) String status,
            @RequestParam(required = false) Integer dias) {
        StringBuilder sb = new StringBuilder("\uFEFFData/hora;Regra;Categoria;Gatilho;Origem;Status;Dura\u00e7\u00e3o (ms);"
                + "Entidades;Resultado;Erro\r\n");
        Instant inicio = desde(dias);
        // Pagina em blocos de 200 (limite do serviço) até 10.000 linhas para não estourar memória.
        for (int pg = 0; pg < 50; pg++) {
            List<Execucao> bloco = service.historico(regraId, status, inicio, pg, 200).itens();
            for (Execucao e : bloco) {
                sb.append(String.join(";", List.of(e.iniciadoEm().toString(), esc(e.regraNome()), esc(e.categoria()),
                        esc(e.gatilho()), esc(e.origem()), esc(e.status()), String.valueOf(e.duracaoMs()),
                        String.valueOf(e.entidades()), esc(e.resultado()), esc(e.erro())))).append("\r\n");
            }
            if (bloco.size() < 200) break;
        }
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename("execucoes.csv").build().toString())
                .contentType(MediaType.parseMediaType("text/csv; charset=UTF-8"))
                .body(sb.toString().getBytes(StandardCharsets.UTF_8));
    }

    private static Instant desde(Integer dias) {
        return dias == null || dias <= 0 ? null : LocalDate.now(FUSO).minusDays(dias - 1L).atStartOfDay(FUSO).toInstant();
    }

    private static SalvaDTO salva(AutomacaoService.Criada c) {
        return new SalvaDTO(dto(c.regra()), c.webhookToken(),
                c.webhookToken() == null ? null : "/webhooks/automacao/" + c.regra().regra().id());
    }

    private static RegraDTO dto(View v) {
        var r = v.regra();
        Instant prox = r.proximaExecucao() != null && r.proximaExecucao().getEpochSecond() > 250_000_000_000L ? null
                : r.proximaExecucao();
        return new RegraDTO(r.id().toString(), r.nome(), r.descricao(), r.categoria(), r.prioridade(), r.status(),
                v.gatilho(), v.condicao(), v.acoes(), v.gatilhoTexto(), v.condicaoTexto(), v.acoesTexto(),
                r.ultimaExecucao(), prox, r.totalExecucoes(), v.taxaSucesso(), r.falhasConsecutivas(),
                r.webhookTokenHash() != null, r.version(), r.criadoPorNome(), r.criadoEm());
    }

    private static String esc(String v) {
        if (v == null) {
            return "";
        }
        String s = !v.isEmpty() && "=+-@\t\r".indexOf(v.charAt(0)) >= 0 ? "'" + v : v;
        return s.contains(";") || s.contains("\"") || s.contains("\n") ? "\"" + s.replace("\"", "\"\"") + "\"" : s;
    }
}
