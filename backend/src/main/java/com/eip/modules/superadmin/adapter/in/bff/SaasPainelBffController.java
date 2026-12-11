package com.eip.modules.superadmin.adapter.in.bff;

import com.eip.modules.subscription.api.AssinaturaAdminPort;
import com.eip.modules.superadmin.application.EventosProdutoService;
import com.eip.modules.superadmin.application.SaasPainelService;
import com.eip.platform.error.ResourceNotFoundException;
import com.eip.platform.tenant.OrganizationContext;
import com.eip.platform.tenant.OrganizationContextHolder;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Command Center (painel, parametros, operacoes sobre assinaturas) e Eventos de Produto. Somente Super Admin. */
@RestController
@RequiredArgsConstructor
public class SaasPainelBffController {

    private final SaasPainelService painel;
    private final EventosProdutoService eventos;
    private final AssinaturaAdminPort assinaturas;

    public record ParametrosRequest(Map<String, BigDecimal> valores) {
    }

    public record PlanoRequest(String planCode, String intervalo) {
    }

    public record SuspensaoRequest(String motivo) {
    }

    @GetMapping("/bff/super-admin/saas/painel")
    @PreAuthorize("@rbac.can('super-admin/saas','view')")
    public SaasPainelService.Painel painel(@RequestParam(defaultValue = "false") boolean atualizar) {
        return painel.painel(atualizar);
    }

    @GetMapping("/bff/super-admin/saas/parametros")
    @PreAuthorize("@rbac.can('super-admin/saas','view')")
    public List<SaasPainelService.Parametro> parametros() {
        return painel.parametros();
    }

    @PutMapping("/bff/super-admin/saas/parametros")
    @PreAuthorize("@rbac.can('super-admin/saas','edit')")
    public List<SaasPainelService.Parametro> salvarParametros(@RequestBody ParametrosRequest req) {
        OrganizationContext c = OrganizationContextHolder.currentOrNull();
        return painel.salvarParametros(req.valores(), c == null ? null : c.userId());
    }

    @GetMapping("/bff/super-admin/saas/planos")
    @PreAuthorize("@rbac.can('super-admin/saas','view')")
    public List<AssinaturaAdminPort.Plano> planos() {
        return assinaturas.planos();
    }

    @GetMapping("/bff/super-admin/saas/tenants/{orgId}/assinatura")
    @PreAuthorize("@rbac.can('super-admin/saas','view')")
    public AssinaturaAdminPort.Resumo assinatura(@PathVariable UUID orgId) {
        return assinaturas.resumo(orgId)
                .orElseThrow(() -> new ResourceNotFoundException("Empresa sem assinatura: " + orgId));
    }

    @PostMapping("/bff/super-admin/saas/tenants/{orgId}/plano")
    @PreAuthorize("@rbac.can('super-admin/saas','edit')")
    public void alterarPlano(@PathVariable UUID orgId, @RequestBody PlanoRequest req) {
        assinaturas.alterarPlano(orgId, req.planCode(), req.intervalo());
        painel.invalidar();
    }

    @PostMapping("/bff/super-admin/saas/tenants/{orgId}/suspender")
    @PreAuthorize("@rbac.can('super-admin/saas','edit')")
    public void suspender(@PathVariable UUID orgId, @RequestBody SuspensaoRequest req) {
        assinaturas.suspender(orgId, req.motivo());
        painel.invalidar();
    }

    @PostMapping("/bff/super-admin/saas/tenants/{orgId}/reativar")
    @PreAuthorize("@rbac.can('super-admin/saas','edit')")
    public void reativar(@PathVariable UUID orgId) {
        assinaturas.reativar(orgId);
        painel.invalidar();
    }

    @GetMapping("/bff/super-admin/eventos-produto/resumo")
    @PreAuthorize("@rbac.can('super-admin/eventos-produto','view')")
    public EventosProdutoService.Resumo resumoEventos(@RequestParam(defaultValue = "30") int dias) {
        return eventos.resumo(dias);
    }

    @GetMapping("/bff/super-admin/eventos-produto/fluxo")
    @PreAuthorize("@rbac.can('super-admin/eventos-produto','view')")
    public List<EventosProdutoService.Evento> fluxo(@RequestParam(defaultValue = "30") int dias,
            @RequestParam(required = false) String tipo, @RequestParam(required = false) String q) {
        return eventos.eventos(dias, tipo, q);
    }

    @GetMapping("/bff/super-admin/eventos-produto/tipos")
    @PreAuthorize("@rbac.can('super-admin/eventos-produto','view')")
    public List<EventosProdutoService.Tipo> tipos() {
        return eventos.tipos();
    }
}
