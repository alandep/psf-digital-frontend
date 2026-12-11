package com.eip.platform.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.eip.platform.security.AccessPolicyService.AccessSnapshot;
import com.eip.platform.security.LicenseGate.LicenseMode;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PerfilPersonalizadoRulesTest {

    private static AccessSnapshot perfil(LicenseMode mode, Map<String, Set<String>> perms) {
        return new AccessSnapshot(UUID.randomUUID(), UUID.randomUUID(), "N", "n@x.com", "PERFIL:" + UUID.randomUUID(), false, mode,
                null, Map.of(), Map.of(), "Exportador", perms);
    }

    @Test
    void telasDoCatalogoSeguemAsPermissoesMarcadas() {
        var s = perfil(LicenseMode.FULL, Map.of("logistica/embarque", Set.of("view", "edit"), "admin/usuarios", Set.of("view")));
        assertThat(AccessPolicyService.can(s, "logistica/embarque", "view")).isTrue();
        assertThat(AccessPolicyService.can(s, "logistica/embarque", "edit")).isTrue();
        assertThat(AccessPolicyService.can(s, "logistica/embarque", "delete")).isFalse();
        assertThat(AccessPolicyService.can(s, "compliance/licencas", "view")).isFalse();
        // Perfil personalizado pode receber telas de administracao.
        assertThat(AccessPolicyService.can(s, "admin/usuarios", "view")).isTrue();
        assertThat(AccessPolicyService.can(s, "admin/usuarios", "create")).isFalse();
    }

    @Test
    void aliasesEValidateSaoNormalizados() {
        var s = perfil(LicenseMode.FULL, Map.of("clientes/visao-360", Set.of("view"), "compliance/licencas", Set.of("view", "edit")));
        assertThat(AccessPolicyService.can(s, "crm/clientes", "view")).isTrue();
        assertThat(AccessPolicyService.can(s, "compliance/licencas", "validate")).isTrue();
    }

    @Test
    void telasForaDoCatalogoSeguemARegraOperacional() {
        var s = perfil(LicenseMode.FULL, Map.of());
        assertThat(AccessPolicyService.can(s, "notificacoes/centro", "view")).isTrue();
        assertThat(AccessPolicyService.can(s, "admin/assinatura", "view")).isFalse();
        assertThat(AccessPolicyService.can(s, "super-admin/saas", "view")).isFalse();
    }

    @Test
    void licencaSomenteLeituraPrevaleceSobreOPerfil() {
        var s = perfil(LicenseMode.READ_ONLY, Map.of("logistica/embarque", Set.of("view", "edit")));
        assertThat(AccessPolicyService.can(s, "logistica/embarque", "view")).isTrue();
        assertThat(AccessPolicyService.can(s, "logistica/embarque", "edit")).isFalse();
    }

    @Test
    void lerPermissoesDescartaTelasEAcoesDesconhecidas() {
        var p = AccessPolicyService.lerPermissoes("""
                [{"screenId":"dashboards_principal","actions":["view","delete"]},
                 {"screenId":"tela/inexistente","actions":["view"]},
                 {"screenId":"orders","actions":["create"]}]""");
        assertThat(p).containsOnlyKeys("dashboards/principal", "exportacoes/pedidos");
        assertThat(p.get("dashboards/principal")).containsExactly("view");
        assertThat(AccessPolicyService.lerPermissoes("{lixo")).isEmpty();
        assertThat(AccessPolicyService.lerPermissoes(AccessPolicyService.escreverPermissoes(p))).isEqualTo(p);
    }

    @Test
    void catalogoTemAsTelasEPermissoesDaTela() {
        assertThat(CatalogoTelas.totalTelas()).isEqualTo(65);
        assertThat(CatalogoTelas.totalPermissoes()).isEqualTo(269);
        assertThat(AccessPolicyService.perfilId("PERFIL:" + "3f2c1a8e-9b7d-4c21-8a55-0e6f2d9b1c47".toUpperCase())).isNotNull();
        assertThat(AccessPolicyService.perfilId("ANALISTA")).isNull();
    }
}
