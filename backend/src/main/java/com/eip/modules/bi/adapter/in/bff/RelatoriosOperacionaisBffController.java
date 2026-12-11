package com.eip.modules.bi.adapter.in.bff;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.eip.modules.bi.application.RelatorioComplianceService;
import com.eip.modules.bi.application.RelatorioComplianceService.Requisito;
import com.eip.modules.bi.application.RelatorioExportacoesService;
import com.eip.modules.bi.application.RelatorioLogisticoService;
import com.eip.modules.bi.application.RelatorioRentabilidadeService;
import com.eip.platform.reporting.ArquivoTabela;

import lombok.RequiredArgsConstructor;

/**
 * Relatorios de Rentabilidade, Logistico e de Compliance (docs/relatorios-operacionais-contract.md).
 * RBAC {@code relatorios/rentabilidade}, {@code relatorios/logistica}, {@code relatorios/compliance}.
 */
@RestController
@RequiredArgsConstructor
public class RelatoriosOperacionaisBffController {

    private static final DateTimeFormatter D = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final Map<String, String> ST_COMP = Map.of("CONFORME", "Conforme", "PARCIAL", "Parcial", "NAO_CONFORME",
            "N\u00e3o conforme", "NAO_AVALIADO", "N\u00e3o avaliado");
    private static final Map<String, String> ST_EMB = Map.of("PLANEJADO", "Planejado", "EM_TRANSITO", "Em tr\u00e2nsito", "ENTREGUE",
            "Entregue");

    private final RelatorioRentabilidadeService rentabilidade;
    private final RelatorioLogisticoService logistica;
    private final RelatorioComplianceService compliance;

    // ------------------------------------------------------------ rentabilidade

    public record OperacaoDTO(String id, String referencia, String cliente, String produto, String pais, LocalDate data,
            BigDecimal receita, BigDecimal custo, BigDecimal lucro, BigDecimal margemPct, boolean acimaMeta) {
    }

    @GetMapping("/bff/relatorios/rentabilidade/resumo")
    @PreAuthorize("@rbac.can('relatorios/rentabilidade','view')")
    public RelatorioRentabilidadeService.Resumo rentResumo(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dataInicio,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dataFim,
            @RequestParam(required = false) String pais, @RequestParam(required = false) UUID produtoId,
            @RequestParam(required = false) UUID clienteId, @RequestParam(required = false) String q) {
        return rentabilidade.resumo(fr(dataInicio, dataFim, pais, produtoId, clienteId, q));
    }

    @GetMapping("/bff/relatorios/rentabilidade")
    @PreAuthorize("@rbac.can('relatorios/rentabilidade','view')")
    public List<OperacaoDTO> rentOperacoes(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dataInicio,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dataFim,
            @RequestParam(required = false) String pais, @RequestParam(required = false) UUID produtoId,
            @RequestParam(required = false) UUID clienteId, @RequestParam(required = false) String q) {
        return rentabilidade.operacoes(fr(dataInicio, dataFim, pais, produtoId, clienteId, q)).stream().map(o -> {
            var l = o.item().linha();
            return new OperacaoDTO(l.id().toString(), l.referencia(), l.cliente(), l.produto(), l.pais(),
                    l.dataEmbarque() != null ? l.dataEmbarque() : l.criadaEm() == null ? null : l.criadaEm().atZone(java.time.ZoneId.of("America/Sao_Paulo")).toLocalDate(),
                    l.valor(), l.custo(), o.lucro(), o.item().margemPct(), o.acimaMeta());
        }).toList();
    }

    @GetMapping("/bff/relatorios/rentabilidade/relatorio.{tipo:pdf|xlsx}")
    @PreAuthorize("@rbac.can('relatorios/rentabilidade','export')")
    public ResponseEntity<byte[]> rentArquivo(@PathVariable String tipo,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dataInicio,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dataFim,
            @RequestParam(required = false) String pais, @RequestParam(required = false) UUID produtoId,
            @RequestParam(required = false) UUID clienteId, @RequestParam(required = false) String q) {
        var f = fr(dataInicio, dataFim, pais, produtoId, clienteId, q);
        List<String> cab = List.of("Opera\u00e7\u00e3o", "Cliente", "Produto", "Pa\u00eds", "Receita (USD)", "Custo (USD)", "Lucro (USD)",
                "Margem (%)", "Meta");
        List<List<String>> linhas = rentOperacoes(dataInicio, dataFim, pais, produtoId, clienteId, q).stream()
                .map(o -> List.of(nv(o.referencia()), nv(o.cliente()), nv(o.produto()), nv(o.pais()), o.receita().toPlainString(),
                        o.custo().toPlainString(), o.lucro().toPlainString(), o.margemPct().toPlainString(),
                        o.acimaMeta() ? "Acima" : "Abaixo")).toList();
        if ("xlsx".equals(tipo)) {
            return ArquivoTabela.xlsx("relatorio-rentabilidade", "Rentabilidade", cab, linhas);
        }
        var r = rentabilidade.resumo(f);
        return ArquivoTabela.pdf("relatorio-rentabilidade", "Relat\u00f3rio de Rentabilidade", List.of(
                "Receita (USD): " + r.receitaTotal().toPlainString(), "Custo (USD): " + r.custoTotal().toPlainString(),
                "Margem m\u00e9dia: " + (r.margemMedia() == null ? "sem dados" : r.margemMedia() + "%"), "Meta: " + r.metaMargem() + "%",
                "Acima/abaixo da meta: " + r.acimaMeta() + "/" + r.abaixoMeta()), cab, linhas);
    }

    // ------------------------------------------------------------ logistica

    public record EmbarqueDTO(String id, String referencia, String navio, String origem, String destino, int containers,
            LocalDate partida, LocalDate chegada, boolean chegadaPrevista, Integer transitDias, String status, String armador,
            BigDecimal custo, String moeda, Boolean pontual, Integer atrasoDias, boolean atrasado) {
    }

    @GetMapping("/bff/relatorios/logistica/resumo")
    @PreAuthorize("@rbac.can('relatorios/logistica','view')")
    public RelatorioLogisticoService.Resumo logResumo(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dataInicio,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dataFim,
            @RequestParam(required = false) String portoOrigem, @RequestParam(required = false) String armador,
            @RequestParam(required = false) String status, @RequestParam(required = false) String q) {
        return logistica.resumo(new RelatorioLogisticoService.Filtro(dataInicio, dataFim, portoOrigem, armador, status, q));
    }

    @GetMapping("/bff/relatorios/logistica")
    @PreAuthorize("@rbac.can('relatorios/logistica','view')")
    public List<EmbarqueDTO> logEmbarques(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dataInicio,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dataFim,
            @RequestParam(required = false) String portoOrigem, @RequestParam(required = false) String armador,
            @RequestParam(required = false) String status, @RequestParam(required = false) String q) {
        return logistica.itens(new RelatorioLogisticoService.Filtro(dataInicio, dataFim, portoOrigem, armador, status, q)).stream()
                .map(i -> {
                    var e = i.embarque();
                    return new EmbarqueDTO(e.id().toString(), e.referencia(), e.navio(), e.portoOrigem(), e.portoDestino(),
                            e.containers(), e.etd(), e.ata() != null ? e.ata() : e.eta(), e.ata() == null, i.transitDias(), e.status(),
                            e.armador(), e.custo(), e.moeda(), i.pontual(), i.atrasoDias(), i.atrasado());
                }).toList();
    }

    @GetMapping("/bff/relatorios/logistica/relatorio.{tipo:pdf|xlsx}")
    @PreAuthorize("@rbac.can('relatorios/logistica','export')")
    public ResponseEntity<byte[]> logArquivo(@PathVariable String tipo,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dataInicio,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dataFim,
            @RequestParam(required = false) String portoOrigem, @RequestParam(required = false) String armador,
            @RequestParam(required = false) String status, @RequestParam(required = false) String q) {
        boolean x = "xlsx".equals(tipo);
        List<String> cab = List.of("Embarque", "Navio", "Origem", "Destino", "Containers", "Partida", "Chegada", "Transit (d)", "Status",
                "Armador", "Custo", "Moeda", "Pontual", "Atraso (d)");
        List<List<String>> linhas = logEmbarques(dataInicio, dataFim, portoOrigem, armador, status, q).stream()
                .map(e -> List.of(nv(e.referencia()), nv(e.navio()), nv(e.origem()), nv(e.destino()), String.valueOf(e.containers()),
                        data(e.partida(), x), data(e.chegada(), x) + (e.chegadaPrevista() && e.chegada() != null ? " (prev.)" : ""),
                        e.transitDias() == null ? "" : String.valueOf(e.transitDias()), ST_EMB.getOrDefault(e.status(), nv(e.status())),
                        nv(e.armador()), e.custo() == null ? "" : e.custo().toPlainString(), nv(e.moeda()),
                        e.pontual() == null ? "" : e.pontual() ? "Sim" : "N\u00e3o", e.atrasoDias() == null ? "" : String.valueOf(e.atrasoDias())))
                .toList();
        if (x) {
            return ArquivoTabela.xlsx("relatorio-logistico", "Embarques", cab, linhas);
        }
        var r = logistica.resumo(new RelatorioLogisticoService.Filtro(dataInicio, dataFim, portoOrigem, armador, status, q));
        return ArquivoTabela.pdf("relatorio-logistico", "Relat\u00f3rio Log\u00edstico", List.of("Embarques: " + r.totalEmbarques(),
                "OTIF: " + (r.otif() == null ? "sem dados" : r.otif() + "%"),
                "Transit m\u00e9dio: " + (r.transitMedio() == null ? "sem dados" : r.transitMedio() + " d"),
                "Containers: " + r.totalContainers(), "Atrasados: " + r.atrasados()), cab, linhas);
    }

    // ------------------------------------------------------------ compliance

    @GetMapping("/bff/relatorios/compliance/resumo")
    @PreAuthorize("@rbac.can('relatorios/compliance','view')")
    public RelatorioComplianceService.Resumo compResumo() {
        return compliance.resumo();
    }

    @GetMapping("/bff/relatorios/compliance")
    @PreAuthorize("@rbac.can('relatorios/compliance','view')")
    public List<Requisito> compRequisitos(@RequestParam(required = false) String area, @RequestParam(required = false) String status,
            @RequestParam(required = false) String q) {
        return compliance.requisitos(area, status, q);
    }

    @GetMapping("/bff/relatorios/compliance/relatorio.{tipo:pdf|xlsx}")
    @PreAuthorize("@rbac.can('relatorios/compliance','export')")
    public ResponseEntity<byte[]> compArquivo(@PathVariable String tipo, @RequestParam(required = false) String area,
            @RequestParam(required = false) String status, @RequestParam(required = false) String q) {
        List<String> cab = List.of("\u00c1rea", "Requisito", "Base legal", "Status", "Conformidade (%)", "Risco (%)", "Detalhe",
                "A\u00e7\u00f5es pendentes", "Prazo");
        List<List<String>> linhas = compliance.requisitos(area, status, q).stream().map(r -> List.of(r.area(), r.requisito(),
                r.baseLegal(), ST_COMP.get(r.status().name()), r.conformidadePct() == null ? "" : String.valueOf(r.conformidadePct()),
                r.risco() == null ? "" : String.valueOf(r.risco()), nv(r.detalhe()), String.valueOf(r.acoesPendentes()),
                data(r.prazo(), "xlsx".equals(tipo)))).toList();
        if ("xlsx".equals(tipo)) {
            return ArquivoTabela.xlsx("relatorio-compliance", "Compliance", cab, linhas);
        }
        var s = compliance.resumo();
        return ArquivoTabela.pdf("relatorio-compliance", "Relat\u00f3rio de Compliance", List.of("Requisitos: " + s.total(),
                "Conformes: " + s.conformes(), "Parciais: " + s.parciais(), "N\u00e3o conformes: " + s.naoConformes(),
                "Score geral: " + (s.scoreGeral() == null ? "sem dados" : s.scoreGeral() + "%")), cab, linhas);
    }

    private static RelatorioExportacoesService.Filtro fr(LocalDate di, LocalDate df, String pais, UUID produto, UUID cliente, String q) {
        return new RelatorioExportacoesService.Filtro(di, df, pais, produto, cliente, null, q);
    }

    private static String data(LocalDate d, boolean iso) {
        return d == null ? "" : iso ? d.toString() : d.format(D);
    }

    private static String nv(String s) {
        return s == null ? "" : s;
    }
}
