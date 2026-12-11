package com.eip.modules.bi.adapter.in.bff;

import java.util.ArrayList;
import java.util.List;

import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.eip.modules.bi.application.DataExplorerService;
import com.eip.modules.bi.application.DataExplorerService.Plano;
import com.eip.modules.bi.application.DataExplorerService.Resultado;
import com.eip.modules.bi.domain.CatalogoExplorer;
import com.eip.modules.bi.domain.CatalogoExplorer.Consulta;
import com.eip.platform.reporting.ArquivoTabela;

import lombok.RequiredArgsConstructor;

/**
 * Data Explorer (docs/data-explorer-contract.md). RBAC {@code analytics/data-explorer}. Consultas salvas continuam em
 * {@code /bff/bi/consultas} (queryJson = {@link Consulta}).
 */
@RestController
@RequestMapping("/bff/bi/explorer")
@RequiredArgsConstructor
public class DataExplorerBffController {

    static final String VIEW = "@rbac.can('analytics/data-explorer','view')";
    static final String EXPORT = "@rbac.can('analytics/data-explorer','export')";

    private final DataExplorerService service;

    public record CatalogoDTO(List<CatalogoExplorer.Dataset> datasets, List<CatalogoExplorer.Rapida> rapidas,
            List<String> agregacoes) {
    }

    public record PerguntaDTO(String pergunta) {
    }

    @GetMapping("/catalogo")
    @PreAuthorize(VIEW)
    public CatalogoDTO catalogo() {
        return new CatalogoDTO(CatalogoExplorer.DATASETS, CatalogoExplorer.RAPIDAS,
                java.util.Arrays.stream(CatalogoExplorer.Agregacao.values()).map(Enum::name).toList());
    }

    @GetMapping("/valores")
    @PreAuthorize(VIEW)
    public List<String> valores(@RequestParam String dataset, @RequestParam String dimensao) {
        return service.valores(dataset, dimensao);
    }

    @PostMapping("/executar")
    @PreAuthorize(VIEW)
    public Resultado executar(@RequestBody Consulta consulta) {
        return service.executar(consulta);
    }

    @PostMapping("/ia/planejar")
    @PreAuthorize(VIEW)
    public Plano planejar(@RequestBody PerguntaDTO body) {
        return service.planejar(body == null ? null : body.pergunta());
    }

    @PostMapping("/exportar.{tipo:csv|pdf|xlsx}")
    @PreAuthorize(EXPORT)
    public ResponseEntity<byte[]> exportar(@PathVariable String tipo, @RequestBody Consulta consulta) {
        Resultado r = service.executar(consulta);
        List<String> cab = List.of("Grupo", "Valor", "%");
        List<List<String>> linhas = new ArrayList<>();
        r.itens().forEach(i -> linhas.add(List.of(i.rotulo(), i.valor().toPlainString(),
                i.percentual() == null ? "" : i.percentual().toPlainString())));
        return switch (tipo) {
            case "csv" -> ArquivoTabela.csv("data-explorer", cab, linhas);
            case "xlsx" -> ArquivoTabela.xlsx("data-explorer", "Consulta", cab, linhas);
            default -> ArquivoTabela.pdf("data-explorer", "Data Explorer", List.of(r.descricao(),
                    r.total() == null ? "" : "Total: " + r.total().toPlainString()), cab, linhas);
        };
    }
}
