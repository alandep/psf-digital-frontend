package com.eip.modules.admin.adapter.out.persistence;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.eip.modules.admin.domain.port.out.TenantSubscriptionPort;

import lombok.RequiredArgsConstructor;

/**
 * JPA implementation of {@link TenantSubscriptionPort}. RLS applies: the caller
 * binds the target organization before invoking it.
 */
@Component
@RequiredArgsConstructor
public class TenantSubscriptionJpaAdapter implements TenantSubscriptionPort {

    private final AdminSubscriptionJpaRepository subRepo;
    private final AdminPlanFeatureJpaRepository planFeatureRepo;
    private final AdminOrgEntitlementJpaRepository orgEntitlementRepo;

    @Override
    public void createSubscription(InitialSubscription s) {
        OffsetDateTime now = OffsetDateTime.now();
        AdminSubscriptionEntity sub = new AdminSubscriptionEntity();
        sub.setId(UUID.randomUUID());
        sub.setOrganizationId(s.organizationId());
        sub.setPlanCode(s.planCode());
        sub.setPlanName(s.planName());
        sub.setBillingInterval(s.billingInterval());
        sub.setAmount(s.amount());
        sub.setStatus(s.status());
        sub.setCurrentPeriodStart(s.periodStart());
        sub.setCurrentPeriodEnd(s.periodEnd());
        sub.setTrialEnd(s.trialEnd());
        sub.setCancelAtPeriodEnd(false);
        sub.setCreatedAt(now);
        sub.setUpdatedAt(now);
        subRepo.save(sub);
    }

    @Override
    public void applyPlanEntitlements(UUID organizationId, String planCode, OffsetDateTime now) {
        List<AdminPlanFeatureEntity> features = planFeatureRepo.findByPlanCode(planCode);
        for (AdminPlanFeatureEntity f : features) {
            AdminOrgEntitlementEntity e = new AdminOrgEntitlementEntity();
            e.setOrganizationId(organizationId);
            e.setFeatureKey(f.getFeatureKey());
            e.setEnabled(f.isEnabled());
            e.setLimitValue(f.getLimitValue());
            e.setAppliedPlan(planCode);
            e.setUpdatedAt(now);
            orgEntitlementRepo.save(e);
        }
    }

    @Override
    public void restrictToInvite(UUID organizationId, java.util.Set<String> modules, java.math.BigDecimal aiCredits,
            java.math.BigDecimal ocrPages, OffsetDateTime now) {
        java.util.Map<String, AdminOrgEntitlementEntity> atuais = new java.util.HashMap<>();
        for (AdminOrgEntitlementEntity e : orgEntitlementRepo.findAll()) {
            if (organizationId.equals(e.getOrganizationId())) {
                atuais.put(e.getFeatureKey(), e);
            }
        }
        java.util.Set<String> chaves = new java.util.TreeSet<>(atuais.keySet());
        chaves.addAll(modules);
        for (String key : chaves) {
            boolean modulo = key.startsWith("mod.");
            boolean limiteConvite = ("limit.ai_credits".equals(key) && aiCredits != null)
                    || ("limit.ocr_pages".equals(key) && ocrPages != null);
            if (!modulo && !limiteConvite) {
                continue;
            }
            AdminOrgEntitlementEntity e = atuais.get(key);
            if (e == null) {
                e = new AdminOrgEntitlementEntity();
                e.setOrganizationId(organizationId);
                e.setFeatureKey(key);
            }
            if (modulo) {
                e.setEnabled(modules.contains(key));
            } else {
                e.setEnabled(true);
                e.setLimitValue("limit.ai_credits".equals(key) ? aiCredits : ocrPages);
            }
            e.setAppliedPlan(INVITE_MARK);
            e.setUpdatedAt(now);
            orgEntitlementRepo.save(e);
        }
        // Limites que o plano não trazia.
        for (String key : java.util.List.of("limit.ai_credits", "limit.ocr_pages")) {
            java.math.BigDecimal v = "limit.ai_credits".equals(key) ? aiCredits : ocrPages;
            if (v != null && !atuais.containsKey(key)) {
                AdminOrgEntitlementEntity e = new AdminOrgEntitlementEntity();
                e.setOrganizationId(organizationId);
                e.setFeatureKey(key);
                e.setEnabled(true);
                e.setLimitValue(v);
                e.setAppliedPlan(INVITE_MARK);
                e.setUpdatedAt(now);
                orgEntitlementRepo.save(e);
            }
        }
    }
}
