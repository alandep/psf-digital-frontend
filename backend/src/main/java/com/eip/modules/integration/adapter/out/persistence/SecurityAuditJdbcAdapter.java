package com.eip.modules.integration.adapter.out.persistence;

import java.util.UUID;

import org.springframework.stereotype.Component;

import com.eip.modules.integration.domain.port.out.SecurityAuditPort;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/** Grava eventos em {@code security_event}; falhas de auditoria nunca quebram a operacao. */
@Slf4j
@Component
@RequiredArgsConstructor
class SecurityAuditJdbcAdapter implements SecurityAuditPort {

    private final TenantJdbc tenant;

    @Override
    public void record(UUID userId, UUID organizationId, String type, String ip) {
        try {
            tenant.inTenant(organizationId, jdbc -> jdbc.update(
                    "insert into security_event (id, user_id, organization_id, type, ip) values (?, ?, ?, ?, ?)",
                    UUID.randomUUID(), userId, organizationId, type,
                    ip == null ? null : (ip.length() > 64 ? ip.substring(0, 64) : ip)));
        } catch (RuntimeException ex) {
            log.warn("Falha ao registrar security_event {}: {}", type, ex.getClass().getSimpleName());
        }
    }
}
