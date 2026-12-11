package com.eip.modules.admin.adapter.out.persistence;

import java.time.OffsetDateTime;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.eip.modules.admin.domain.port.out.TenantIdentityPort;
import com.eip.modules.admin.domain.port.out.TenantProvisioningPort;

import lombok.RequiredArgsConstructor;

/** Implementação JPA da {@link TenantIdentityPort} (mesmas tabelas e regras do cadastro público). */
@Component
@RequiredArgsConstructor
class TenantIdentityJpaAdapter implements TenantIdentityPort {

    private final AdminAppUserJpaRepository userRepo;
    private final AdminUserCredentialJpaRepository credentialRepo;
    private final AdminOrganizationJpaRepository orgRepo;
    private final LegalEntityJpaRepository legalRepo;
    private final AdminMembershipJpaRepository membershipRepo;
    private final TenantProvisioningPort tenantProvisioning;

    @Override
    public boolean emailEmUso(String emailNormalizado) {
        return userRepo.findByEmail(emailNormalizado).isPresent();
    }

    @Override
    public boolean cpfEmUso(String cpfLookupHash) {
        return userRepo.findFirstByCpfLookupHashOrderByCreatedAtDesc(cpfLookupHash).isPresent();
    }

    @Override
    public boolean cnpjEmUso(String cnpjDigitos) {
        if (cnpjDigitos == null || cnpjDigitos.isEmpty()) {
            return false;
        }
        return legalRepo.findAll().stream()
                .anyMatch(le -> le.getCnpj() != null && cnpjDigitos.equals(le.getCnpj().replaceAll("\\D", "")));
    }

    @Override
    public boolean taxIdEmUso(String pais, String taxId) {
        if (taxId == null || taxId.isBlank()) {
            return false;
        }
        String alvo = normalizar(taxId);
        return legalRepo.findAll().stream()
                .anyMatch(le -> le.getTaxId() != null && alvo.equals(normalizar(le.getTaxId()))
                        && (pais == null || pais.equalsIgnoreCase(le.getPais())));
    }

    private static String normalizar(String v) {
        return v.replaceAll("[^A-Za-z0-9]", "").toUpperCase();
    }

    @Override
    public IdentidadeCriada criar(NovaIdentidade n) {
        OffsetDateTime now = OffsetDateTime.now();
        UUID userId = UUID.randomUUID();
        UUID orgId = UUID.randomUUID();

        AdminAppUserEntity user = new AdminAppUserEntity();
        user.setId(userId);
        user.setName(n.nome());
        user.setEmail(n.email());
        user.setCpfLookupHash(n.cpfLookupHash());
        user.setDocTipo(n.docTipo());
        user.setDocNumero(n.docNumero());
        user.setDocPais(n.docPais());
        user.setPhone(n.telefone());
        user.setStatus("ACTIVE");
        user.setCreatedAt(now);
        userRepo.save(user);

        AdminUserCredentialEntity cred = new AdminUserCredentialEntity();
        cred.setUserId(userId);
        cred.setPasswordHash(n.senhaHash());
        cred.setMustChangePassword(false);
        cred.setFailedAttempts(0);
        cred.setUpdatedAt(now);
        credentialRepo.save(cred);

        AdminOrganizationEntity org = new AdminOrganizationEntity();
        org.setId(orgId);
        org.setName(n.nomeFantasia() != null && !n.nomeFantasia().isBlank() ? n.nomeFantasia() : n.razaoSocial());
        org.setOwnerUserId(userId);
        org.setStatus("ACTIVE");
        org.setCreatedAt(now);
        org.setGcpTenantId(tenantProvisioning.provisionTenant(orgId, org.getName()));
        orgRepo.save(org);

        LegalEntityEntity legal = new LegalEntityEntity();
        legal.setId(UUID.randomUUID());
        legal.setOrganizationId(orgId);
        legal.setCnpj(n.cnpj());
        legal.setTaxIdType(n.taxIdType());
        legal.setTaxId(n.taxId());
        legal.setRazaoSocial(n.razaoSocial());
        legal.setNomeFantasia(n.nomeFantasia());
        legal.setSegmento(n.segmento());
        legal.setPais(n.paisEmpresa());
        legal.setResponsavel(n.nome());
        legal.setEmail(n.email());
        legal.setTelefone(n.telefone());
        legal.setCreatedAt(now);
        legalRepo.save(legal);

        AdminMembershipEntity membership = new AdminMembershipEntity();
        membership.setId(UUID.randomUUID());
        membership.setOrganizationId(orgId);
        membership.setUserId(userId);
        membership.setRole("ADMINISTRADOR");
        membership.setStatus("ACTIVE");
        membership.setJoinedAt(now);
        membershipRepo.save(membership);

        return new IdentidadeCriada(orgId, userId);
    }
}
