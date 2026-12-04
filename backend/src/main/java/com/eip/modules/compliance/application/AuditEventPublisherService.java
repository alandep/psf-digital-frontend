package com.eip.modules.compliance.application;

import java.time.OffsetDateTime;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.eip.modules.compliance.api.AuditEventPublisherPort;
import com.eip.modules.compliance.domain.model.AuditEvent;
import com.eip.modules.compliance.domain.port.out.AuditEventRepositoryPort;

import lombok.RequiredArgsConstructor;

/** Implements {@link AuditEventPublisherPort} appending to the audit trail via the outbound port. */
@Service
@RequiredArgsConstructor
public class AuditEventPublisherService implements AuditEventPublisherPort {

    private final AuditEventRepositoryPort repo;

    @Override
    @Transactional
    public void publicar(UUID organizationId, UUID actorId, String action, String resourceType, String resourceId) {
        repo.registrar(new AuditEvent(UUID.randomUUID(), organizationId, actorId, action, resourceType,
                resourceId, OffsetDateTime.now()));
    }
}
