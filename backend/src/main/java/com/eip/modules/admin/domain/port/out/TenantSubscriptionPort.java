package com.eip.modules.admin.domain.port.out;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Writes the tenant-scoped (RLS) subscription and entitlement snapshot of an
 * organization. Callers must run inside a transaction whose org context is the
 * target organization (see {@code TenantScope}).
 */
public interface TenantSubscriptionPort {

    /** Inserts the first subscription of a freshly created organization. */
    void createSubscription(InitialSubscription subscription);

    /** (Re)applies the plan's {@code plan_feature} rows as the org entitlements. */
    void applyPlanEntitlements(UUID organizationId, String planCode, OffsetDateTime now);

    /**
     * Convite de Experimentação: restringe os módulos ({@code mod.*}) aos selecionados e aplica os limites de IA e
     * OCR (null mantém o do plano). As linhas ficam com {@code applied_plan = 'CONVITE'}, e o licenciamento
     * deixa de liberar todos os módulos no trial para esta organização. Uma troca de plano reaplica o plano.
     */
    void restrictToInvite(UUID organizationId, java.util.Set<String> modules, java.math.BigDecimal aiCredits,
            java.math.BigDecimal ocrPages, OffsetDateTime now);

    /** Marca de {@code applied_plan} das permissões vindas de convite. */
    String INVITE_MARK = "CONVITE";

    record InitialSubscription(UUID organizationId, String planCode, String planName,
            String billingInterval, BigDecimal amount, String status,
            OffsetDateTime periodStart, OffsetDateTime periodEnd, OffsetDateTime trialEnd) {
    }
}
