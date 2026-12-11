package com.eip.modules.subscription.application;

import com.eip.modules.subscription.api.AssinaturaAdminPort;
import com.eip.modules.subscription.application.BillingCommands.ChangePlanCommand;
import com.eip.platform.error.BusinessRuleException;
import com.eip.platform.error.CamposInvalidosException;
import com.eip.platform.security.AccessPolicyService;
import com.eip.platform.tenant.OrganizationContext;
import com.eip.platform.tenant.OrganizationContextHolder;
import com.eip.platform.tenant.TenantScope;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Implementacao das operacoes de Super Admin sobre a assinatura de um Tenant. */
@Service
@RequiredArgsConstructor
public class AssinaturaAdminService implements AssinaturaAdminPort {

    private final JdbcTemplate jdbc;
    private final TenantScope tenantScope;
    private final BillingService billing;
    private final AccessPolicyService accessPolicy;

    private static UUID ator() {
        OrganizationContext c = OrganizationContextHolder.currentOrNull();
        return c == null ? null : c.userId();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Resumo> resumo(UUID org) {
        return tenantScope.runAs(org, ator(), () -> {
            var subs = jdbc.queryForList("""
                    select status, plan_code, plan_name, billing_interval, amount, coupon_code, coupon_price,
                           coupon_cycles_remaining, current_period_start, current_period_end, trial_end, next_due_date,
                           billing_type, payment_brand, payment_last4, asaas_subscription_id, cancel_at_period_end,
                           suspension_reason, suspended_at
                      from subscription where organization_id = ? order by created_at desc limit 1""", org);
            if (subs.isEmpty()) {
                return Optional.<Resumo>empty();
            }
            Map<String, Object> s = subs.get(0);
            List<Fatura> faturas = jdbc.query("""
                    select number, period, amount, net_value, status, due_date, paid_at, billing_type, invoice_url
                      from invoice where organization_id = ? order by coalesce(due_date, issued_at::date) desc limit 12""",
                    (rs, i) -> new Fatura(rs.getString("number"), rs.getString("period"), rs.getBigDecimal("amount"),
                            rs.getBigDecimal("net_value"), rs.getString("status"), rs.getObject("due_date", LocalDate.class),
                            rs.getObject("paid_at", OffsetDateTime.class), rs.getString("billing_type"), rs.getString("invoice_url")),
                    org);
            java.math.BigDecimal valor = (java.math.BigDecimal) s.get("amount");
            Integer ciclos = (Integer) s.get("coupon_cycles_remaining");
            java.math.BigDecimal cobrado = s.get("coupon_price") != null && ciclos != null && ciclos > 0
                    ? (java.math.BigDecimal) s.get("coupon_price") : valor;
            String asaas = (String) s.get("asaas_subscription_id");
            String cartao = s.get("payment_last4") == null ? null
                    : (s.get("payment_brand") == null ? "" : s.get("payment_brand") + " ") + "\u2022\u2022\u2022\u2022 " + s.get("payment_last4");
            return Optional.of(new Resumo((String) s.get("status"), (String) s.get("plan_code"), (String) s.get("plan_name"),
                    (String) s.get("billing_interval"), valor, cobrado, odt(s.get("current_period_start")),
                    odt(s.get("current_period_end")), odt(s.get("trial_end")), ld(s.get("next_due_date")),
                    (String) s.get("billing_type"), cartao, asaas != null && !asaas.isBlank(),
                    Boolean.TRUE.equals(s.get("cancel_at_period_end")), (String) s.get("coupon_code"),
                    (String) s.get("suspension_reason"), odt(s.get("suspended_at")), faturas));
        });
    }

    @Override
    @Transactional(readOnly = true)
    public List<Plano> planos() {
        return jdbc.query("select code, name, monthly_price, annual_price from plan where active order by monthly_price",
                (rs, i) -> new Plano(rs.getString("code"), rs.getString("name"), rs.getBigDecimal("monthly_price"),
                        rs.getBigDecimal("annual_price")));
    }

    @Override
    @Transactional
    public void alterarPlano(UUID org, String planCode, String intervalo) {
        if (planCode == null || planCode.isBlank()) {
            throw new CamposInvalidosException(Map.of("planCode", "Selecione o plano"));
        }
        tenantScope.runAs(org, ator(), () -> {
            billing.changePlan(new ChangePlanCommand(planCode.trim().toUpperCase(), intervalo));
        });
        accessPolicy.evict(org);
    }

    @Override
    @Transactional
    public void suspender(UUID org, String motivo) {
        String m = motivo == null ? "" : motivo.trim();
        if (m.length() < 5) {
            throw new CamposInvalidosException(Map.of("motivo", "Informe o motivo da suspens\u00e3o (m\u00ednimo 5 caracteres)"));
        }
        String motivoFinal = m.length() > 500 ? m.substring(0, 500) : m;
        int n = tenantScope.runAs(org, ator(), () -> jdbc.update("""
                update subscription set suspended_from_status = status, status = 'SUSPENDED', suspension_reason = ?,
                       suspended_at = now(), updated_at = now(), version = version + 1
                 where id = (select id from subscription where organization_id = ? order by created_at desc limit 1)
                   and status not in ('SUSPENDED', 'TERMINATED')""", motivoFinal, org));
        if (n == 0) {
            throw new BusinessRuleException("A assinatura desta empresa j\u00e1 est\u00e1 suspensa, encerrada ou n\u00e3o existe.");
        }
        accessPolicy.evict(org);
    }

    @Override
    @Transactional
    public void reativar(UUID org) {
        int n = tenantScope.runAs(org, ator(), () -> jdbc.update("""
                update subscription set status = coalesce(suspended_from_status, 'ACTIVE'), suspended_from_status = null,
                       suspension_reason = null, suspended_at = null, updated_at = now(), version = version + 1
                 where id = (select id from subscription where organization_id = ? order by created_at desc limit 1)
                   and status = 'SUSPENDED'""", org));
        if (n == 0) {
            throw new BusinessRuleException("A assinatura desta empresa n\u00e3o est\u00e1 suspensa.");
        }
        accessPolicy.evict(org);
    }

    @Override
    @Transactional
    public OffsetDateTime prorrogarTrial(UUID org, int dias) {
        if (dias < 1 || dias > 90) {
            throw new CamposInvalidosException(Map.of("dias", "Prorrogue entre 1 e 90 dias"));
        }
        List<OffsetDateTime> fim = tenantScope.runAs(org, ator(), () -> jdbc.query("""
                update subscription
                   set trial_end = greatest(coalesce(trial_end, now()), now()) + make_interval(days => ?),
                       current_period_end = greatest(coalesce(trial_end, now()), now()) + make_interval(days => ?),
                       updated_at = now(), version = version + 1
                 where id = (select id from subscription where organization_id = ? order by created_at desc limit 1)
                   and status = 'TRIALING'
                returning trial_end""", (rs, i) -> rs.getObject(1, OffsetDateTime.class), dias, dias, org));
        if (fim.isEmpty()) {
            throw new BusinessRuleException("A empresa não está em experimentação (a assinatura não está em trial).");
        }
        accessPolicy.evict(org);
        return fim.get(0);
    }

    private static OffsetDateTime odt(Object o) {
        if (o instanceof OffsetDateTime d) {
            return d;
        }
        if (o instanceof java.sql.Timestamp t) {
            return t.toInstant().atOffset(java.time.ZoneOffset.UTC);
        }
        return null;
    }

    private static LocalDate ld(Object o) {
        if (o instanceof LocalDate d) {
            return d;
        }
        if (o instanceof java.sql.Date d) {
            return d.toLocalDate();
        }
        return null;
    }
}
