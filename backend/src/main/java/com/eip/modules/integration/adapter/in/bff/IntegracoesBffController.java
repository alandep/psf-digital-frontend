package com.eip.modules.integration.adapter.in.bff;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.format.annotation.DateTimeFormat;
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

import com.eip.modules.integration.application.IntegrationHealthService;
import com.eip.modules.integration.application.IntegrationViews.CredentialCommand;
import com.eip.modules.integration.application.IntegrationViews.CredentialView;
import com.eip.modules.integration.application.IntegrationViews.StatusView;
import com.eip.modules.integration.application.PtaxService;
import com.eip.modules.integration.application.PtaxService.PtaxCotacaoView;
import com.eip.modules.integration.application.SiscomexCredentialService;
import com.eip.modules.integration.application.SiscomexQueryService;
import com.eip.modules.integration.application.SiscomexQueryService.ModeloView;
import com.eip.modules.integration.application.SiscomexQueryService.QueryView;
import com.eip.modules.integration.domain.model.IntegrationProvider;
import com.eip.modules.integration.domain.model.PtaxMoeda;
import com.eip.platform.tenant.OrganizationContext;
import com.eip.platform.tenant.OrganizationContextHolder;

import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;

/**
 * BFF das integracoes governamentais (contrato docs/integrations-government.md, secao 3).
 * Leitura de status exige apenas sessao autenticada (vale em qualquer modo de licenca);
 * testes e credenciais exigem as telas {@code integracoes/*}. Nenhuma resposta contem
 * segredo, JWT ou CSRF. Somente leitura nos orgaos.
 */
@RestController
@RequestMapping("/bff/integracoes")
@RequiredArgsConstructor
public class IntegracoesBffController {

    private final IntegrationHealthService health;
    private final SiscomexCredentialService credentials;
    private final PtaxService ptax;
    private final SiscomexQueryService queries;

    @GetMapping("/status")
    public List<StatusView> status() {
        return health.status(org());
    }

    @PostMapping("/status/atualizar")
    public List<StatusView> atualizar() {
        OrganizationContext c = ctx();
        return health.refresh(org(c), c.userId());
    }

    @PostMapping("/{provider}/testar")
    @PreAuthorize("@rbac.can('integracoes/status','edit')")
    public StatusView testar(@PathVariable String provider, HttpServletRequest request) {
        OrganizationContext c = ctx();
        return health.test(org(c), c.userId(), request.getRemoteAddr(), IntegrationProvider.fromPath(provider));
    }

    @GetMapping("/siscomex/credenciais")
    @PreAuthorize("@rbac.can('integracoes/siscomex','view')")
    public CredentialView credenciais() {
        return credentials.view(org());
    }

    @PutMapping("/siscomex/credenciais")
    @PreAuthorize("@rbac.can('integracoes/siscomex','edit')")
    public CredentialView salvar(@RequestBody CredentialCommand body, HttpServletRequest request) {
        OrganizationContext c = ctx();
        return credentials.save(org(c), c.userId(), request.getRemoteAddr(), body);
    }

    @DeleteMapping("/siscomex/credenciais")
    @PreAuthorize("@rbac.can('integracoes/siscomex','edit')")
    public void remover(HttpServletRequest request) {
        OrganizationContext c = ctx();
        credentials.delete(org(c), c.userId(), request.getRemoteAddr());
    }

    @GetMapping("/bacen/ptax/moedas")
    @PreAuthorize("@rbac.can('integracoes/status','view')")
    public List<PtaxMoeda> moedas() {
        return ptax.moedas();
    }

    @GetMapping("/bacen/ptax/cotacao")
    @PreAuthorize("@rbac.can('integracoes/status','view')")
    public PtaxCotacaoView cotacao(@RequestParam(defaultValue = "USD") String moeda,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate data) {
        return ptax.cotacao(moeda, data);
    }

    @GetMapping("/bacen/ptax/historico")
    @PreAuthorize("@rbac.can('integracoes/status','view')")
    public List<PtaxCotacaoView> historico(@RequestParam(defaultValue = "USD") String moeda,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate inicio,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fim) {
        return ptax.historico(moeda, inicio, fim);
    }

    @GetMapping("/siscomex/due/{numero}")
    @PreAuthorize("@rbac.can('integracoes/siscomex','view')")
    public QueryView due(@PathVariable String numero, HttpServletRequest request) {
        OrganizationContext c = ctx();
        return queries.due(org(c), c.userId(), request.getRemoteAddr(), numero);
    }

    @GetMapping("/siscomex/lpco/modelo/{codigo}")
    @PreAuthorize("@rbac.can('integracoes/siscomex','view')")
    public QueryView modelo(@PathVariable String codigo, HttpServletRequest request) {
        OrganizationContext c = ctx();
        return queries.modelo(org(c), c.userId(), request.getRemoteAddr(), codigo);
    }

    @GetMapping("/siscomex/lpco/{numero}")
    @PreAuthorize("@rbac.can('integracoes/siscomex','view')")
    public QueryView lpco(@PathVariable String numero, HttpServletRequest request) {
        OrganizationContext c = ctx();
        return queries.lpco(org(c), c.userId(), request.getRemoteAddr(), numero);
    }

    @GetMapping("/mapa/lpco/modelos")
    @PreAuthorize("@rbac.can('integracoes/mapa','view')")
    public List<ModeloView> mapaModelos(HttpServletRequest request) {
        OrganizationContext c = ctx();
        return queries.mapaModelos(org(c), c.userId(), request.getRemoteAddr());
    }

    @GetMapping("/mapa/lpco/{numero}")
    @PreAuthorize("@rbac.can('integracoes/mapa','view')")
    public QueryView mapaLpco(@PathVariable String numero, HttpServletRequest request) {
        OrganizationContext c = ctx();
        return queries.lpco(org(c), c.userId(), request.getRemoteAddr(), numero);
    }

    private static OrganizationContext ctx() {
        return OrganizationContextHolder.current();
    }

    private static UUID org(OrganizationContext c) {
        return UUID.fromString(c.organizationId().asString());
    }

    private static UUID org() {
        return org(ctx());
    }
}
