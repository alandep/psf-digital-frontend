package com.eip.modules.cms.domain.port.in;

import com.eip.modules.cms.domain.model.AccessProfile;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Inbound port: manage tenant access profiles (roles). Tenant-scoped.
 */
public interface GerenciarPerfisAcessoUseCase {

    List<PerfilView> listar();

    PerfilView porId(UUID id);

    PerfilView criar(CriarPerfilCommand cmd);

    PerfilView atualizar(UUID id, AtualizarPerfilCommand cmd);

    void remover(UUID id);

    /** Perfis de sistema (papeis) e personalizados, com usuarios e telas liberadas. */
    Painel painel();

    /** Perfis atribuiveis a usuarios (combos de Equipe e Usuarios). */
    List<Opcao> opcoes();

    /** Command to create an access profile. */
    record CriarPerfilCommand(String name, String description, String color, String permissions) {
    }

    /** Command to update an access profile. */
    record AtualizarPerfilCommand(String name, String description, String color, String permissions) {
    }

    /** Read view of an access profile. */
    record PerfilView(
            UUID id,
            String name,
            String description,
            String color,
            boolean isSystem,
            String permissions,
            long version) {

        public static PerfilView from(AccessProfile p) {
            return new PerfilView(p.id(), p.name(), p.description(), p.color(),
                    p.isSystem(), p.permissions(), p.version());
        }
    }

    record Permissao(String screenId, List<String> actions) {
    }

    /**
     * Perfil no painel. {@code role} e o valor gravado na membership (papel de sistema ou {@code PERFIL:<uuid>}).
     */
    record PerfilResumo(String id, String role, String name, String description, String color, boolean system,
            long usersCount, int telasLiberadas, List<Permissao> permissions, Long version, OffsetDateTime updatedAt) {
    }

    record Metricas(long totalPerfis, long perfisSistema, long perfisCustom, int totalTelas, int totalPermissoes) {
    }

    record Painel(List<PerfilResumo> perfis, Metricas metricas) {
    }

    record Opcao(String valor, String nome, boolean sistema) {
    }
}
