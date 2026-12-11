package com.eip.modules.export.adapter.in.bff;

import com.eip.modules.export.application.CatalogoProdutoService;
import com.eip.modules.export.domain.port.out.CatalogoProdutoPort;
import com.eip.modules.integration.api.NcmLookupApi;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Catalogo de Produtos (tela produtos/catalogo). */
@RestController
@RequestMapping("/bff/produtos/catalogo")
@RequiredArgsConstructor
public class CatalogoProdutoBffController {

    private static final String VIEW = "@rbac.can('produtos/catalogo','view')";
    private static final String CREATE = "@rbac.can('produtos/catalogo','create')";
    private static final String EDIT = "@rbac.can('produtos/catalogo','edit')";
    private final CatalogoProdutoService service;

    public record ImportacaoRequest(List<Map<String, Object>> products) {
    }

    @PostMapping("/consulta")
    @PreAuthorize(VIEW)
    public List<Map<String, Object>> listar(@RequestBody(required = false) Map<String, Object> filtros) {
        return service.listar(filtros);
    }

    @GetMapping("/{id}")
    @PreAuthorize(VIEW)
    public Map<String, Object> porId(@PathVariable UUID id) {
        return service.porId(id);
    }

    @GetMapping("/{id}/versoes")
    @PreAuthorize(VIEW)
    public List<CatalogoProdutoPort.Versao> versoes(@PathVariable UUID id) {
        return service.versoes(id);
    }

    @PostMapping
    @PreAuthorize(CREATE)
    public Map<String, Object> criar(@RequestBody Map<String, Object> produto) {
        return service.criar(produto);
    }

    @PutMapping("/{id}")
    @PreAuthorize(EDIT)
    public Map<String, Object> atualizar(@PathVariable UUID id, @RequestBody Map<String, Object> produto) {
        return service.atualizar(id, produto);
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("@rbac.can('produtos/catalogo','delete')")
    public Map<String, String> excluir(@PathVariable UUID id) {
        return Map.of("resultado", service.excluir(id));
    }

    @PostMapping("/importacao")
    @PreAuthorize(CREATE)
    public Map<String, Object> importar(@RequestBody ImportacaoRequest req) {
        return service.importar(req.products());
    }

    @PostMapping("/validacao")
    @PreAuthorize(VIEW)
    public Map<String, Object> validar(@RequestBody Map<String, Object> produto) {
        Object id = produto.get("product_id");
        UUID uuid = null;
        try {
            uuid = id == null || String.valueOf(id).isBlank() ? null : UUID.fromString(String.valueOf(id));
        } catch (IllegalArgumentException ignored) {
            // id local (ainda nao salvo)
        }
        return service.validar(produto, uuid);
    }

    @PostMapping("/duplicados")
    @PreAuthorize(VIEW)
    public Map<String, Object> duplicados(@RequestBody Map<String, Object> produto) {
        return service.duplicados(produto);
    }

    @GetMapping("/busca")
    @PreAuthorize(VIEW)
    public Map<String, Object> busca(@RequestParam String q) {
        return service.busca(q);
    }

    @GetMapping("/estatisticas")
    @PreAuthorize(VIEW)
    public Map<String, Object> estatisticas() {
        return service.estatisticas();
    }

    @GetMapping("/opcoes")
    @PreAuthorize(VIEW)
    public Map<String, Object> opcoes() {
        return service.opcoes();
    }

    @PostMapping("/ia/criar")
    @PreAuthorize(CREATE)
    public Map<String, Object> criarComIa(@RequestBody Map<String, Object> req) {
        return service.criarComIa(req);
    }

    @PostMapping("/{id}/ia/enriquecer")
    @PreAuthorize(EDIT)
    public Map<String, Object> enriquecer(@PathVariable UUID id) {
        return service.enriquecer(id);
    }

    @GetMapping("/ncm/{codigo}")
    @PreAuthorize(VIEW)
    public Map<String, Object> ncm(@PathVariable String codigo) {
        return service.ncm(codigo);
    }

    @GetMapping("/ncm")
    @PreAuthorize(VIEW)
    public List<NcmLookupApi.Ncm> buscarNcm(@RequestParam String q) {
        return service.buscarNcm(q);
    }
}
