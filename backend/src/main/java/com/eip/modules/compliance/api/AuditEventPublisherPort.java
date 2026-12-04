package com.eip.modules.compliance.api;

import java.util.UUID;

/**
 * Public API of the compliance module for appending business events to the
 * append-only audit trail ({@code audit_event}). Other modules (e.g. logistics)
 * publish through this port instead of touching compliance tables.
 */
public interface AuditEventPublisherPort {

    /**
     * Appends an audit event in the caller's transaction. The tenant is enforced by RLS.
     *
     * @param organizationId tenant owning the event
     * @param actorId        authenticated user that performed the action (may be {@code null} for system actions)
     * @param action         action name, e.g. {@code EMBARQUE_UPDATE}
     * @param resourceType   resource type, e.g. {@code EMBARQUE}
     * @param resourceId     identifier of the affected resource
     */
    void publicar(UUID organizationId, UUID actorId, String action, String resourceType, String resourceId);
}
