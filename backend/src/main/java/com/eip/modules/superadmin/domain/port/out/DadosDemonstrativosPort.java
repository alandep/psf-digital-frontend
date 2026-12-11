package com.eip.modules.superadmin.domain.port.out;

import java.util.UUID;

/**
 * Dados demonstrativos de um Tenant de experimentação: registros fictícios marcados com "[DEMO]" (clientes,
 * produtos com NCM real, exportações em etapas diferentes e um embarque), rastreados para remoção posterior.
 */
public interface DadosDemonstrativosPort {

    /** Cria o conjunto fictício na organização. @return quantidade de registros criados (0 se já existia). */
    int gerar(UUID organizationId, UUID userId);

    /** Remove somente os registros fictícios criados por {@link #gerar}. @return quantidade removida */
    int remover(UUID organizationId, UUID userId);

    /** Quantidade de registros fictícios ainda presentes. */
    int contar(UUID organizationId);
}
