package com.eip.modules.cms.application;

import com.eip.modules.cms.domain.model.AccessProfile;
import com.eip.modules.cms.domain.port.in.GerenciarPerfisAcessoUseCase;
import com.eip.modules.cms.domain.port.out.AccessProfileRepositoryPort;
import com.eip.platform.error.BusinessRuleException;
import com.eip.platform.error.CamposInvalidosException;
import com.eip.platform.error.ResourceNotFoundException;
import com.eip.platform.outbox.OutboxPublisher;
import com.eip.platform.security.AccessPolicyService;
import com.eip.platform.security.CatalogoTelas;
import com.eip.platform.tenant.OrganizationContextHolder;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Perfis de acesso do Tenant. Perfis de sistema sao os papeis fixos da plataforma (somente leitura);
 * perfis personalizados ficam em {@code access_profile} e sao aplicados pelo {@link AccessPolicyService}
 * quando a membership tem papel {@code PERFIL:<id>}.
 */
@Service
@RequiredArgsConstructor
public class AccessProfileService implements GerenciarPerfisAcessoUseCase {

    private record Sistema(String role, String nome, String descricao, String cor, Map<String, Set<String>> perms) {
    }

    private static final List<Sistema> SISTEMA = List.of(
            new Sistema("ADMINISTRADOR", "Administrador", "Acesso total a todas as telas e funcionalidades do sistema.",
                    "#1976d2", CatalogoTelas.todas()),
            new Sistema("ANALISTA", "Operacional",
                    "Acesso completo \u00e0s telas operacionais, sem Administra\u00e7\u00e3o e Integra\u00e7\u00f5es Governamentais.",
                    "#2e7d32", CatalogoTelas.operacional()),
            new Sistema("VISUALIZADOR", "Visualizador", "Acesso somente leitura \u00e0s telas operacionais.", "#546e7a",
                    CatalogoTelas.somenteLeitura()));
    /** Papeis legados: aparecem no painel apenas quando ha membros com eles. */
    private static final Map<String, String> LEGADOS = Map.of("GERENTE", "Gerente", "OPERADOR", "Operador", "COMPLIANCE",
            "Compliance (papel)", "FINANCEIRO", "Financeiro (papel)", "LEITOR", "Leitor", "ADMIN", "Admin (legado)");
    private static final java.util.regex.Pattern COR = java.util.regex.Pattern.compile("^#[0-9a-fA-F]{6}$");

    private final AccessProfileRepositoryPort repo;
    private final OutboxPublisher outbox;
    private final AccessPolicyService accessPolicy;

    private static UUID currentOrg() {
        return OrganizationContextHolder.current().organizationId().value();
    }

    @Override
    @Transactional(readOnly = true)
    public List<PerfilView> listar() {
        return repo.listar(currentOrg()).stream().map(PerfilView::from).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public PerfilView porId(UUID id) {
        return PerfilView.from(load(id));
    }

    @Override
    @Transactional(readOnly = true)
    public Painel painel() {
        UUID org = currentOrg();
        Map<String, Long> membros = repo.membrosPorPapel(org);
        List<PerfilResumo> out = new ArrayList<>();
        for (Sistema s : SISTEMA) {
            out.add(resumo(s.role(), s.role(), s.nome(), s.descricao(), s.cor(), true, membros.getOrDefault(s.role(), 0L),
                    s.perms(), null));
        }
        LEGADOS.forEach((role, nome) -> {
            long n = membros.getOrDefault(role, 0L);
            if (n > 0) {
                out.add(resumo(role, role, nome, "Papel legado. Reatribua estes usu\u00e1rios a um perfil atual.", "#78909c",
                        true, n, "LEITOR".equals(role) ? CatalogoTelas.somenteLeitura() : CatalogoTelas.operacional(), null));
            }
        });
        List<AccessProfile> custom = repo.listar(org).stream()
                .sorted(Comparator.comparing(p -> p.name().toLowerCase(Locale.ROOT))).toList();
        for (AccessProfile p : custom) {
            String role = AccessPolicyService.PERFIL_PREFIX + p.id();
            out.add(resumo(p.id().toString(), role, p.name(), p.description(), p.color(), false,
                    membros.getOrDefault(role.toUpperCase(Locale.ROOT), 0L), AccessPolicyService.lerPermissoes(p.permissions()),
                    p.version()));
        }
        long sistema = out.stream().filter(PerfilResumo::system).count();
        return new Painel(out, new Metricas(out.size(), sistema, out.size() - sistema, CatalogoTelas.totalTelas(),
                CatalogoTelas.totalPermissoes()));
    }

    @Override
    @Transactional(readOnly = true)
    public List<Opcao> opcoes() {
        List<Opcao> out = new ArrayList<>();
        SISTEMA.forEach(s -> out.add(new Opcao(s.role(), s.nome(), true)));
        repo.listar(currentOrg()).stream().sorted(Comparator.comparing(p -> p.name().toLowerCase(Locale.ROOT)))
                .forEach(p -> out.add(new Opcao(AccessPolicyService.PERFIL_PREFIX + p.id(), p.name(), false)));
        return out;
    }

    @Override
    @Transactional
    public PerfilView criar(CriarPerfilCommand cmd) {
        UUID org = currentOrg();
        Map<String, Set<String>> perms = validar(org, null, cmd.name(), cmd.color(), cmd.permissions());
        AccessProfile p = AccessProfile.novo(org, cmd.name().trim(), texto(cmd.description()), cmd.color(),
                AccessPolicyService.escreverPermissoes(perms));
        AccessProfile salvo = repo.salvar(p);
        outbox.record("AccessProfile", salvo.id().toString(), org, "PerfilCriado",
                CmsSupport.payload("accessProfileId", salvo.id(), org));
        accessPolicy.evict(org);
        return PerfilView.from(salvo);
    }

    @Override
    @Transactional
    public PerfilView atualizar(UUID id, AtualizarPerfilCommand cmd) {
        UUID org = currentOrg();
        AccessProfile p = load(id);
        if (p.isSystem()) {
            throw new BusinessRuleException("Perfil de sistema nao pode ser alterado");
        }
        Map<String, Set<String>> perms = validar(org, id, cmd.name(), cmd.color() == null ? p.color() : cmd.color(),
                cmd.permissions());
        p.renomear(cmd.name().trim(), texto(cmd.description()));
        if (cmd.color() != null) {
            p.recolorir(cmd.color());
        }
        p.alterarPermissoes(AccessPolicyService.escreverPermissoes(perms));
        AccessProfile salvo = repo.salvar(p);
        outbox.record("AccessProfile", salvo.id().toString(), org, "PerfilAtualizado",
                CmsSupport.payload("accessProfileId", salvo.id(), org));
        accessPolicy.evict(org);
        return PerfilView.from(salvo);
    }

    @Override
    @Transactional
    public void remover(UUID id) {
        UUID org = currentOrg();
        AccessProfile p = load(id);
        if (p.isSystem()) {
            throw new BusinessRuleException("Perfil de sistema nao pode ser removido");
        }
        long emUso = repo.membrosPorPapel(org).getOrDefault((AccessPolicyService.PERFIL_PREFIX + id).toUpperCase(Locale.ROOT), 0L);
        if (emUso > 0) {
            throw new BusinessRuleException("Perfil em uso por " + emUso
                    + " usu\u00e1rio(s). Atribua outro perfil a eles antes de excluir.");
        }
        repo.remover(id, org);
        outbox.record("AccessProfile", id.toString(), org, "PerfilAtualizado",
                CmsSupport.payload("accessProfileId", id, org));
        accessPolicy.evict(org);
    }

    private Map<String, Set<String>> validar(UUID org, UUID id, String nome, String cor, String permissions) {
        Map<String, String> erros = new LinkedHashMap<>();
        String n = nome == null ? "" : nome.trim();
        if (n.isEmpty()) {
            erros.put("name", "Informe o nome do perfil");
        } else if (n.length() > 80) {
            erros.put("name", "M\u00e1ximo de 80 caracteres");
        } else {
            String k = n.toLowerCase(Locale.ROOT);
            boolean duplicado = SISTEMA.stream().anyMatch(s -> s.nome().toLowerCase(Locale.ROOT).equals(k))
                    || repo.listar(org).stream().anyMatch(p -> !p.id().equals(id) && p.name().trim().toLowerCase(Locale.ROOT).equals(k));
            if (duplicado) {
                erros.put("name", "J\u00e1 existe um perfil com este nome");
            }
        }
        if (cor != null && !COR.matcher(cor).matches()) {
            erros.put("color", "Cor inv\u00e1lida");
        }
        Map<String, Set<String>> perms = AccessPolicyService.lerPermissoes(permissions);
        if (perms.isEmpty()) {
            erros.put("permissions", "Selecione ao menos uma permiss\u00e3o");
        }
        if (!erros.isEmpty()) {
            throw new CamposInvalidosException(erros);
        }
        return perms;
    }

    private static PerfilResumo resumo(String id, String role, String nome, String desc, String cor, boolean sistema, long users,
            Map<String, Set<String>> perms, Long version) {
        List<Permissao> l = new ArrayList<>();
        perms.forEach((tela, acoes) -> l.add(new Permissao(tela, List.copyOf(acoes))));
        return new PerfilResumo(id, role, nome, desc, cor == null ? "#1976d2" : cor, sistema, users, l.size(), l, version, null);
    }

    private static String texto(String s) {
        if (s == null || s.isBlank()) {
            return null;
        }
        String t = s.trim();
        return t.length() > 300 ? t.substring(0, 300) : t;
    }

    private AccessProfile load(UUID id) {
        return repo.porId(id, currentOrg())
                .orElseThrow(() -> new ResourceNotFoundException("Perfil de acesso nao encontrado: " + id));
    }
}
