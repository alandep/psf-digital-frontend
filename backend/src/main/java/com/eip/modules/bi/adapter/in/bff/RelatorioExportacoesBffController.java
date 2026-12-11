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
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.eip.modules.bi.application.RelatorioExportacoesService;
import com.eip.modules.bi.application.RelatorioExportacoesService.Filtro;
import com.eip.modules.bi.application.RelatorioExportacoesService.Item;
import com.eip.modules.bi.application.RelatorioExportacoesService.Resumo;
import com.eip.modules.bi.domain.port.out.RelatorioExportacoesPort.Opcao;
import com.eip.platform.reporting.ArquivoTabela;

import lombok.RequiredArgsConstructor;

/** Relatorio de Exportacoes (docs/relatorio-exportacoes-contract.md). RBAC {@code relatorios/exportacoes}. */
@RestController
@RequestMapping("/bff/relatorios/exportacoes")
@RequiredArgsConstructor
public class RelatorioExportacoesBffController {

    static final String VIEW = "@rbac.can('relatorios/exportacoes','view')";
    static final String EXPORT = "@rbac.can('relatorios/exportacoes','export')";
    private static final Map<String, String> ST = Map.of("RASCUNHO", "Rascunho", "AGUARDANDO_EMBARQUE", "Aguardando embarque",
            "EMBARCADO", "Embarcado", "EM_TRANSITO", "Em tr\u00e2nsito", "ENTREGUE", "Entregue");

    private final RelatorioExportacoesService service;

    public record LinhaDTO(String id, String referencia, String cliente, String paisCodigo, String pais, String produto,
            BigDecimal quantidade, String unidade, BigDecimal valor, String moeda, String incoterm, String porto,
            LocalDate dataEmbarque, String status, BigDecimal margemPct, String due) {
    }

    @GetMapping
    @PreAuthorize(VIEW)
    public List<LinhaDTO> listar(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dataInicio,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dataFim,
            @RequestParam(required = false) String pais, @RequestParam(required = false) UUID produtoId,
            @RequestParam(required = false) UUID clienteId, @RequestParam(required = false) String status,
            @RequestParam(required = false) String q) {
        return service.itens(new Filtro(dataInicio, dataFim, pais, produtoId, clienteId, status, q)).stream()
                .map(RelatorioExportacoesBffController::dto).toList();
    }

    @GetMapping("/resumo")
    @PreAuthorize(VIEW)
    public Resumo resumo(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dataInicio,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dataFim,
            @RequestParam(required = false) String pais, @RequestParam(required = false) UUID produtoId,
            @RequestParam(required = false) UUID clienteId, @RequestParam(required = false) String status,
            @RequestParam(required = false) String q) {
        return service.resumo(new Filtro(dataInicio, dataFim, pais, produtoId, clienteId, status, q));
    }

    @GetMapping("/opcoes")
    @PreAuthorize(VIEW)
    public Map<String, List<Opcao>> opcoes() {
        return service.opcoes();
    }

    @GetMapping("/relatorio.{tipo:pdf|xlsx|csv}")
    @PreAuthorize(EXPORT)
    public ResponseEntity<byte[]> relatorio(@PathVariable String tipo,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dataInicio,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dataFim,
            @RequestParam(required = false) String pais, @RequestParam(required = false) UUID produtoId,
            @RequestParam(required = false) UUID clienteId, @RequestParam(required = false) String status,
            @RequestParam(required = false) String q) {
        Filtro f = new Filtro(dataInicio, dataFim, pais, produtoId, clienteId, status, q);
        boolean planilha = !"pdf".equals(tipo);
        DateTimeFormatter d = DateTimeFormatter.ofPattern("dd/MM/yyyy");
        List<String> cab = List.of("Exporta\u00e7\u00e3o", "Cliente", "Pa\u00eds", "Produto", "Volume", "Unidade", "Valor", "Moeda",
                "Incoterm", "Porto", "Data embarque", "Status", "Margem (%)", "DU-E");
        List<List<String>> linhas = service.itens(f).stream().map(i -> {
            var l = i.linha();
            return List.of(nv(l.referencia()), nv(l.cliente()), nv(l.pais()), nv(l.produto()), num(l.quantidade(), planilha),
                    nv(l.unidade()), num(l.valor(), planilha), nv(l.moeda()), nv(l.incoterm()), nv(l.porto()),
                    l.dataEmbarque() == null ? "" : planilha ? l.dataEmbarque().toString() : l.dataEmbarque().format(d),
                    ST.getOrDefault(i.status(), i.status()), num(i.margemPct(), planilha), nv(l.due()));
        }).toList();
        if ("xlsx".equals(tipo)) {
            return ArquivoTabela.xlsx("relatorio-exportacoes", "Exporta\u00e7\u00f5es", cab, linhas);
        }
        if ("csv".equals(tipo)) {
            return ArquivoTabela.csv("relatorio-exportacoes", cab, linhas);
        }
        Resumo r = service.resumo(f);
        return ArquivoTabela.pdf("relatorio-exportacoes", "Relat\u00f3rio de Exporta\u00e7\u00f5es", List.of(
                "Exporta\u00e7\u00f5es: " + r.totalExportacoes(), "Valor total (USD): " + r.valorTotalUsd().toPlainString(),
                "Margem m\u00e9dia: " + (r.margemMedia() == null ? "sem dados" : r.margemMedia() + "%"),
                "Top pa\u00eds: " + (r.topPais() == null ? "\u2014" : r.topPais()),
                "Top produto: " + (r.topProduto() == null ? "\u2014" : r.topProduto()),
                "Volume (t): " + r.volumeToneladas().toPlainString()), cab, linhas);
    }

    private static LinhaDTO dto(Item i) {
        var l = i.linha();
        return new LinhaDTO(l.id().toString(), l.referencia(), l.cliente(), l.paisCodigo(), l.pais(), l.produto(),
                l.quantidade(), l.unidade(), l.valor(), l.moeda(), l.incoterm(), l.porto(), l.dataEmbarque(), i.status(),
                i.margemPct(), l.due());
    }

    private static String num(BigDecimal v, boolean planilha) {
        if (v == null) {
            return "";
        }
        return planilha ? v.stripTrailingZeros().toPlainString()
                : java.text.NumberFormat.getNumberInstance(java.util.Locale.forLanguageTag("pt-BR")).format(v);
    }

    private static String nv(String s) {
        return s == null ? "" : s;
    }
}
