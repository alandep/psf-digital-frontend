package com.eip.modules.configuracoes.adapter.in;

import java.util.List;
import java.util.Map;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.eip.modules.configuracoes.application.ConfiguracoesService;
import com.eip.modules.configuracoes.application.ConfiguracoesService.CategoriaView;

import lombok.RequiredArgsConstructor;

/** Configuracoes do Sistema (docs/configuracoes-auditoria-contract.md). RBAC {@code admin/configuracoes}. */
@RestController
@RequiredArgsConstructor
public class ConfiguracoesBffController {

    private final ConfiguracoesService service;

    public record SalvarDTO(Map<String, String> valores) {
    }

    @GetMapping("/bff/admin/configuracoes")
    @PreAuthorize("@rbac.can('admin/configuracoes','view')")
    public List<CategoriaView> listar() {
        return service.listar();
    }

    @PutMapping("/bff/admin/configuracoes")
    @PreAuthorize("@rbac.can('admin/configuracoes','edit')")
    public List<CategoriaView> salvar(@RequestBody SalvarDTO body) {
        return service.salvar(body == null ? null : body.valores());
    }

    @PostMapping("/bff/admin/configuracoes/{chave}/restaurar")
    @PreAuthorize("@rbac.can('admin/configuracoes','edit')")
    public List<CategoriaView> restaurar(@PathVariable String chave) {
        return service.restaurar(chave);
    }

    /** Valores que afetam o comportamento das telas (qualquer usuario autenticado do Tenant). */
    @GetMapping("/bff/configuracoes/efetivas")
    @PreAuthorize("isAuthenticated()")
    public Map<String, String> efetivas() {
        return service.efetivas();
    }
}
