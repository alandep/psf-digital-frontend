package com.eip.modules.export.domain.port.out;

import java.util.UUID;

/** Exclusão de uma classificação NCM do Tenant. */
public interface NcmClassificationExclusaoPort {

    /** Exclui a classificação da organização; retorna false se ela não existir. */
    boolean excluir(UUID organizationId, UUID id);
}
