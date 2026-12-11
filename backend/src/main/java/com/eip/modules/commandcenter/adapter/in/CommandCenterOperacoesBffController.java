package com.eip.modules.commandcenter.adapter.in;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.eip.modules.commandcenter.application.CommandCenterService;
import com.eip.modules.commandcenter.application.CommandCenterService.Item;
import com.eip.modules.commandcenter.application.CommandCenterService.Marco;
import com.eip.modules.commandcenter.application.CommandCenterService.Metricas;
import com.eip.modules.commandcenter.application.CommandCenterService.Painel;
import com.eip.platform.reporting.ArquivoTabela;

import lombok.RequiredArgsConstructor;

/** Command Center do Tenant (docs/command-center-contract.md). RBAC {@code command-center}. */
@RestController
@RequestMapping("/bff/command-center")
@RequiredArgsConstructor
public class CommandCenterOperacoesBffController {

    static final String VIEW = "@rbac.can('command-center','view')";
    static final String EXPORT = "@rbac.can('command-center','export')";
    private static final Map<String, String> SIT = Map.of("NO_PRAZO", "No prazo", "EM_RISCO", "Em risco", "ATRASADO",
            "Atrasado");
    private static final Map<String, String> RISCO = Map.of("BAIXO", "Baixo", "MEDIO", "M\u00e9dio", "ALTO", "Alto");

    private final CommandCenterService service;

    public record OperacaoDTO(String exportId, String referencia, String cliente, String produto, String origemPorto,
            String origemPais, String destinoPorto, String destinoPais, String statusEmbarque, LocalDate etd, LocalDate eta,
            LocalDate etaOriginal, BigDecimal valor, String moeda, String situacao, String risco, List<String> motivos,
            boolean docsPendentes, boolean bloqueada) {
    }

    public record PainelDTO(Metricas metricas, List<OperacaoDTO> operacoes) {
    }

    @GetMapping("/painel")
    @PreAuthorize(VIEW)
    public PainelDTO painel(@RequestParam(required = false) String q, @RequestParam(required = false) String situacao) {
        Painel p = service.painel(q, situacao);
        return new PainelDTO(p.metricas(), p.operacoes().stream().map(CommandCenterOperacoesBffController::dto).toList());
    }

    @GetMapping("/operacoes/{exportId}/timeline")
    @PreAuthorize(VIEW)
    public List<Marco> timeline(@PathVariable UUID exportId) {
        return service.timeline(exportId);
    }

    @GetMapping("/relatorio.{tipo:csv|pdf}")
    @PreAuthorize(EXPORT)
    public ResponseEntity<byte[]> relatorio(@PathVariable String tipo, @RequestParam(required = false) String q,
            @RequestParam(required = false) String situacao) {
        Painel p = service.painel(q, situacao);
        DateTimeFormatter d = DateTimeFormatter.ofPattern("dd/MM/yyyy");
        NumberFormat n = NumberFormat.getNumberInstance(Locale.forLanguageTag("pt-BR"));
        n.setMinimumFractionDigits(2);
        n.setMaximumFractionDigits(2);
        List<String> cab = List.of("Exporta\u00e7\u00e3o", "Cliente", "Produto", "Origem", "Destino", "Situa\u00e7\u00e3o",
                "ETA", "Risco", "Valor", "Moeda", "Motivos");
        List<List<String>> linhas = p.operacoes().stream().map(i -> {
            var o = i.operacao();
            return List.of(nv(o.referencia()), nv(o.clienteNome()), nv(o.produtoNome()), local(o.origemPorto(), o.origemPais()),
                    local(o.destinoPorto(), o.destinoPais()), SIT.get(i.situacao()), o.eta() == null ? "" : o.eta().format(d),
                    RISCO.get(i.risco()), o.valor() == null ? "" : n.format(o.valor()), nv(o.moeda()),
                    String.join("; ", i.motivos()));
        }).toList();
        if ("csv".equals(tipo)) {
            return ArquivoTabela.csv("command-center", cab, linhas);
        }
        Metricas m = p.metricas();
        return ArquivoTabela.pdf("command-center", "Command Center \u2014 Opera\u00e7\u00f5es Ativas", List.of(
                "Opera\u00e7\u00f5es ativas: " + m.operacoesAtivas(), "OTIF: " + (m.otif() == null ? "sem dados" : m.otif() + "%"),
                "Receita em tr\u00e2nsito (USD): " + n.format(m.receitaEmTransitoUsd()), "Docs pendentes: " + m.docsPendentes(),
                "Alertas compliance: " + m.alertasCompliance(),
                "Ciclo m\u00e9dio: " + (m.cicloMedioDias() == null ? "sem dados" : m.cicloMedioDias() + " dias")), cab, linhas);
    }

    private static OperacaoDTO dto(Item i) {
        var o = i.operacao();
        return new OperacaoDTO(o.exportId().toString(), o.referencia(), o.clienteNome(), o.produtoNome(), o.origemPorto(),
                o.origemPais(), o.destinoPorto(), o.destinoPais(), o.statusEmbarque(), o.etd(), o.eta(), o.etaOriginal(),
                o.valor(), o.moeda(), i.situacao(), i.risco(), i.motivos(), i.docsPendentes(), i.bloqueada());
    }

    private static String local(String porto, String pais) {
        if (porto == null && pais == null) {
            return "";
        }
        return porto == null ? pais : pais == null ? porto : porto + ", " + pais;
    }

    private static String nv(String s) {
        return s == null ? "" : s;
    }
}
