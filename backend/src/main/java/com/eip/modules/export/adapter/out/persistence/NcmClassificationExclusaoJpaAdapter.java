package com.eip.modules.export.adapter.out.persistence;

import java.util.UUID;

import org.springframework.stereotype.Component;

import com.eip.modules.export.domain.port.out.NcmClassificationExclusaoPort;

import lombok.RequiredArgsConstructor;

/** Exclusão de classificação NCM via JPA, sempre filtrada pela organização. */
@Component
@RequiredArgsConstructor
class NcmClassificationExclusaoJpaAdapter implements NcmClassificationExclusaoPort {

    private final NcmClassificationJpaRepository repo;

    @Override
    public boolean excluir(UUID organizationId, UUID id) {
        return repo.findByIdAndOrganizationId(id, organizationId)
                .map(e -> {
                    repo.delete(e);
                    return true;
                })
                .orElse(false);
    }
}
