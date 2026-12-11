package com.eip.modules.admin;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Public API of the admin module used by the billing checkout: provisions a new
 * tenant exactly like the self-service signup (user, organization, legal
 * entity, membership, TRIALING subscription and entitlements) and re-applies
 * plan entitlements after a plan change.
 */
public interface TenantSignupApi {

    /**
     * Creates the tenant in the current transaction (joins it).
     *
     * @throws com.eip.platform.error.BusinessRuleException on validation errors
     *         (invalid CPF/CNPJ, e-mail or CNPJ already registered, ...)
     */
    CreatedTenant createTenant(NewTenant tenant);

    /** Re-applies the plan's entitlements to the organization (current transaction). */
    void applyPlanEntitlements(UUID organizationId, String planCode);

    /**
     * Convite de Experimentação: cria o Tenant com CPF ou documento estrangeiro, empresa brasileira (CNPJ) ou
     * estrangeira (documento fiscal opcional), trial do convite e somente os módulos/limites autorizados.
     *
     * @throws com.eip.platform.error.CamposInvalidosException com os campos inválidos ou já cadastrados
     */
    CreatedTenant createInvitedTenant(InvitedTenant tenant);

    /**
     * @param cpf        CPF (brasileiro) ou vazio, quando o documento estrangeiro é informado
     * @param paisEmpresa ISO-2 do país da empresa (BR exige CNPJ)
     * @param modulos    chaves {@code mod.*} liberadas
     * @param limiteIa   créditos de IA por ciclo (null mantém o do plano)
     * @param limiteOcr  páginas de OCR por ciclo (null mantém o do plano)
     */
    record InvitedTenant(String nome, String email, String telefone, String senha, String cpf, String docTipo,
            String docNumero, String docPais, String razaoSocial, String nomeFantasia, String segmento,
            String paisEmpresa, String cnpj, String taxIdType, String taxId, int diasTeste,
            java.util.Set<String> modulos, BigDecimal limiteIa, BigDecimal limiteOcr) {
        @Override
        public String toString() {
            return "InvitedTenant[email=" + email + ", pais=" + paisEmpresa + "]";
        }
    }

    /** Signup data. {@code amount} is the full plan price for the interval. */
    record NewTenant(String adminName, String adminCpf, String adminEmail, String adminPhone,
            String password, String cnpj, String razaoSocial, String nomeFantasia,
            String segmento, String companyEmail, String companyPhone, String planCode,
            String planName, String billingInterval, BigDecimal amount, int trialDays) {

        @Override
        public String toString() {
            return "NewTenant[cnpj=" + cnpj + ", plan=" + planCode + "]";
        }
    }

    record CreatedTenant(UUID organizationId, UUID userId, OffsetDateTime trialEnd) {
    }
}
