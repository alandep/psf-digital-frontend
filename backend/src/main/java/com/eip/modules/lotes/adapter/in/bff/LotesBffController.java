package com.eip.modules.lotes.adapter.in.bff;

import com.eip.modules.lotes.application.LotesService;
import com.eip.modules.lotes.application.RastreabilidadeService;
import com.eip.modules.lotes.domain.LotesPort;
import com.eip.platform.reporting.ArquivoTabela;
import java.math.BigDecimal;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Controle de Lotes (lotes/controle) e Rastreabilidade (lotes/rastreabilidade). */
@RestController
@RequiredArgsConstructor
public class LotesBffController {

    private static final String VIEW = "@rbac.can('lotes/controle','view')";
    private static final String CREATE = "@rbac.can('lotes/controle','create')";
    private static final String EDIT = "@rbac.can('lotes/controle','edit')";
    private static final String TRACE = "@rbac.can('lotes/rastreabilidade','view')";
    private final LotesService lotes;
    private final RastreabilidadeService trace;

    public record NotasRequest(String notes, Boolean quarentena) {
    }

    public record ReservaRequest(BigDecimal quantity, String destination) {
    }

    public record VinculoRequest(UUID exportId) {
    }

    public record ArmazemRequest(String nome, String cidade, String uf, BigDecimal capacidadeT) {
    }

    public record AtivoRequest(boolean ativo) {
    }

    public record PerguntaRequest(String pergunta) {
    }

    // ------------------------------------------------------------------ controle

    @GetMapping("/bff/lotes")
    @PreAuthorize(VIEW)
    public List<LotesService.LoteView> listar() {
        return lotes.listar();
    }

    @GetMapping("/bff/lotes/referencias")
    @PreAuthorize("@rbac.can('lotes/controle','view') or @rbac.can('lotes/rastreabilidade','view')")
    public Map<String, Object> referencias() {
        return lotes.referencias();
    }

    @GetMapping("/bff/lotes/{id}")
    @PreAuthorize(VIEW)
    public LotesService.LoteView porId(@PathVariable UUID id) {
        return lotes.porId(id);
    }

    @PostMapping("/bff/lotes")
    @PreAuthorize(CREATE)
    public LotesService.LoteView criar(@RequestBody LotesService.Entrada e) {
        return lotes.criar(e);
    }

    @PutMapping("/bff/lotes/{id}")
    @PreAuthorize(EDIT)
    public LotesService.LoteView atualizar(@PathVariable UUID id, @RequestBody LotesService.Entrada e) {
        return lotes.atualizar(id, e);
    }

    @PostMapping("/bff/lotes/{id}/bloquear")
    @PreAuthorize(EDIT)
    public LotesService.LoteView bloquear(@PathVariable UUID id, @RequestBody NotasRequest r) {
        return lotes.bloquear(id, r.notes(), Boolean.TRUE.equals(r.quarentena()));
    }

    @PostMapping("/bff/lotes/{id}/desbloquear")
    @PreAuthorize(EDIT)
    public LotesService.LoteView desbloquear(@PathVariable UUID id, @RequestBody NotasRequest r) {
        return lotes.desbloquear(id, r.notes());
    }

    @PostMapping("/bff/lotes/{id}/reservar")
    @PreAuthorize(EDIT)
    public LotesService.LoteView reservar(@PathVariable UUID id, @RequestBody ReservaRequest r) {
        return lotes.reservar(id, r.quantity(), r.destination());
    }

    @PostMapping("/bff/lotes/{id}/exportacao")
    @PreAuthorize(EDIT)
    public LotesService.LoteView vincular(@PathVariable UUID id, @RequestBody VinculoRequest r) {
        return lotes.vincularExportacao(id, r.exportId());
    }

    @GetMapping("/bff/lotes/{id}/movimentos")
    @PreAuthorize(VIEW)
    public List<LotesPort.Movimento> movimentos(@PathVariable UUID id) {
        return lotes.movimentos(id);
    }

    @GetMapping("/bff/lotes/{id}/inspecoes")
    @PreAuthorize(VIEW)
    public List<LotesPort.Inspecao> inspecoes(@PathVariable UUID id) {
        return lotes.inspecoes(id);
    }

    @PostMapping("/bff/lotes/{id}/inspecoes")
    @PreAuthorize(EDIT)
    public LotesPort.Inspecao inspecionar(@PathVariable UUID id, @RequestBody LotesService.InspecaoEntrada e) {
        return lotes.inspecionar(id, e);
    }

    @GetMapping("/bff/lotes/{id}/insights")
    @PreAuthorize(VIEW)
    public LotesService.Insights insights(@PathVariable UUID id) {
        return lotes.insights(id);
    }

    @PostMapping("/bff/lotes/armazens")
    @PreAuthorize(CREATE)
    public LotesPort.Armazem criarArmazem(@RequestBody ArmazemRequest r) {
        return lotes.criarArmazem(r.nome(), r.cidade(), r.uf(), r.capacidadeT());
    }

    @PostMapping("/bff/lotes/armazens/{id}/ativo")
    @PreAuthorize(EDIT)
    public void ativarArmazem(@PathVariable UUID id, @RequestBody AtivoRequest r) {
        lotes.ativarArmazem(id, r.ativo());
    }

    // ------------------------------------------------------------------ rastreabilidade

    @GetMapping("/bff/rastreabilidade")
    @PreAuthorize(TRACE)
    public List<RastreabilidadeService.TraceLote> rastreio() {
        return trace.listar();
    }

    @GetMapping("/bff/rastreabilidade/metricas")
    @PreAuthorize(TRACE)
    public RastreabilidadeService.Metricas metricas() {
        return trace.metricas();
    }

    @PostMapping("/bff/rastreabilidade/busca")
    @PreAuthorize(TRACE)
    public RastreabilidadeService.Busca busca(@RequestBody PerguntaRequest r) {
        return trace.buscar(r.pergunta());
    }

    @GetMapping("/bff/rastreabilidade/{id}")
    @PreAuthorize(TRACE)
    public RastreabilidadeService.TraceLote rastreioLote(@PathVariable UUID id) {
        return trace.porId(id);
    }

    @GetMapping("/bff/rastreabilidade/{id}/timeline")
    @PreAuthorize(TRACE)
    public List<RastreabilidadeService.TimelineEvent> timeline(@PathVariable UUID id) {
        return trace.timeline(id);
    }

    @PostMapping("/bff/rastreabilidade/{id}/eventos")
    @PreAuthorize("@rbac.can('lotes/rastreabilidade','view') and @rbac.can('lotes/controle','edit')")
    public RastreabilidadeService.TimelineEvent evento(@PathVariable UUID id, @RequestBody RastreabilidadeService.NovoEvento e) {
        return trace.registrarEvento(id, e);
    }

    @GetMapping("/bff/rastreabilidade/{id}/cadeia")
    @PreAuthorize(TRACE)
    public List<RastreabilidadeService.Node> cadeia(@PathVariable UUID id) {
        return trace.cadeia(id);
    }

    @GetMapping("/bff/rastreabilidade/{id}/documentos")
    @PreAuthorize(TRACE)
    public List<RastreabilidadeService.TraceDocument> documentos(@PathVariable UUID id) {
        return trace.documentos(id);
    }

    @GetMapping("/bff/rastreabilidade/{id}/insights")
    @PreAuthorize(TRACE)
    public RastreabilidadeService.Insights insightsTrace(@PathVariable UUID id) {
        return trace.insights(id);
    }

    @GetMapping("/bff/rastreabilidade/relatorio.{tipo:pdf|xlsx}")
    @PreAuthorize("@rbac.can('lotes/rastreabilidade','export')")
    public ResponseEntity<byte[]> relatorio(@PathVariable String tipo, @RequestParam(required = false) String q) {
        DateTimeFormatter f = DateTimeFormatter.ofPattern("dd/MM/yyyy");
        var l = q == null || q.isBlank() ? trace.listar() : trace.buscar(q).lotes();
        List<String> cab = List.of("Lote", "Produto", "Safra", "Fazenda", "Destino", "Cliente", "Status", "Local", "Container", "Navio", "DU-E");
        List<List<String>> linhas = l.stream().map(t -> List.of(nv(t.loteNumber()), nv(t.productName()), nv(t.harvest()), nv(t.farmName()),
                nv(t.destinationCountry()), nv(t.clientName()), nv(t.currentStatus()), nv(t.currentLocation()), nv(t.containerNumber()),
                nv(t.vesselName()), nv(t.dueNumber()))).toList();
        return "pdf".equals(tipo) ? ArquivoTabela.pdf("rastreabilidade", "Rastreabilidade de Lotes",
                List.of("Lotes: " + l.size(), "Gerado em " + f.format(java.time.LocalDate.now())), cab, linhas)
                : ArquivoTabela.xlsx("rastreabilidade", "Rastreabilidade", cab, linhas);
    }

    private static String nv(String s) {
        return s == null ? "" : s;
    }
}
