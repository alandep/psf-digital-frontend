package com.eip.modules.finance.adapter.in.bff;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.http.HttpStatus;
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
import org.springframework.web.multipart.MultipartFile;

import com.eip.modules.finance.application.TradeFinanceService;
import com.eip.platform.error.CamposInvalidosException;
import com.eip.platform.web.RespostaPreenchimentoIa;

/** Trade Finance (RBAC financeiro/trade-finance). */
@RestController
@RequestMapping("/bff/financeiro/trade-finance")
public class TradeFinanceBffController {

    private final TradeFinanceService service;

    public TradeFinanceBffController(TradeFinanceService service) {
        this.service = service;
    }

    public record StatusRequest(String status, String detalhes) {
    }

    public record TextoRequest(String texto) {
    }

    @GetMapping
    @PreAuthorize("@rbac.can('financeiro/trade-finance','view')")
    public List<Map<String, Object>> listar() {
        return service.listar();
    }

    @GetMapping("/opcoes")
    @PreAuthorize("@rbac.can('financeiro/trade-finance','view')")
    public Map<String, Object> opcoes() {
        return service.opcoes();
    }

    @GetMapping("/{id}")
    @PreAuthorize("@rbac.can('financeiro/trade-finance','view')")
    public Map<String, Object> detalhe(@PathVariable UUID id) {
        return service.detalhe(id);
    }

    @PostMapping
    @PreAuthorize("@rbac.can('financeiro/trade-finance','create')")
    public Map<String, Object> criar(@RequestBody TradeFinanceService.Entrada e) {
        return service.salvar(null, e);
    }

    @PutMapping("/{id}")
    @PreAuthorize("@rbac.can('financeiro/trade-finance','edit')")
    public Map<String, Object> atualizar(@PathVariable UUID id, @RequestBody TradeFinanceService.Entrada e) {
        return service.salvar(id, e);
    }

    @PostMapping("/{id}/status")
    @PreAuthorize("@rbac.can('financeiro/trade-finance','edit')")
    public Map<String, Object> status(@PathVariable UUID id, @RequestBody StatusRequest r) {
        return service.mudarStatus(id, r.status(), r.detalhes());
    }

    @PostMapping("/{id}/emendas")
    @PreAuthorize("@rbac.can('financeiro/trade-finance','edit')")
    public Map<String, Object> emendar(@PathVariable UUID id, @RequestBody TradeFinanceService.Emenda e) {
        return service.emendar(id, e);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("@rbac.can('financeiro/trade-finance','delete')")
    public void excluir(@PathVariable UUID id) {
        service.excluir(id);
    }

    @PostMapping("/ia/texto")
    @PreAuthorize("@rbac.can('financeiro/trade-finance','create')")
    public RespostaPreenchimentoIa iaTexto(@RequestBody TextoRequest r) {
        return service.preencherPorTexto(r.texto());
    }

    @PostMapping("/ia/documento")
    @PreAuthorize("@rbac.can('financeiro/trade-finance','create')")
    public RespostaPreenchimentoIa iaDocumento(@RequestParam("file") MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new CamposInvalidosException(Map.of("file", "Arquivo ausente ou vazio"));
        }
        try {
            return service.preencherPorDocumento(file.getOriginalFilename(), file.getBytes());
        } catch (IOException e) {
            throw new CamposInvalidosException(Map.of("file", "Falha ao ler o arquivo"));
        }
    }
}
