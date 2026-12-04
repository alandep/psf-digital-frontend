package com.eip.modules.logistics.adapter.out.persistence;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Component;

import com.eip.modules.logistics.domain.model.LogisticsException;
import com.eip.modules.logistics.domain.port.out.TransportadoraCadastroPort;
import com.eip.modules.logistics.domain.port.out.TransportadoraConsultaPort.CadastroLinha;

import lombok.RequiredArgsConstructor;

/** JPA adapter of {@link TransportadoraCadastroPort}; runs in the caller's transaction (RLS applied). */
@Component
@RequiredArgsConstructor
class TransportadoraCadastroJpaAdapter implements TransportadoraCadastroPort {

    static final String MSG_CNPJ_DUPLICADO = "CNPJ já cadastrado";
    static final String MSG_VERSAO = "O cadastro foi alterado por outro usuário. Recarregue e tente novamente";

    private final TransportadoraJpaRepository repo;

    @Override
    public Optional<CadastroLinha> buscar(UUID org, UUID id) {
        return repo.findByIdAndOrganizationId(id, org).map(TransportadoraCadastroJpaAdapter::linha);
    }

    @Override
    public boolean cnpjExiste(UUID org, String cnpj, UUID excetoId) {
        return excetoId == null
                ? repo.existsByOrganizationIdAndCnpj(org, cnpj)
                : repo.existsByOrganizationIdAndCnpjAndIdNot(org, cnpj, excetoId);
    }

    @Override
    public CadastroLinha criar(UUID org, UUID userId, Dados d) {
        TransportadoraEntity e = new TransportadoraEntity();
        e.setId(UUID.randomUUID());
        e.setOrganizationId(org);
        e.setCreatedBy(userId);
        aplicar(e, d, userId);
        try {
            return linha(repo.saveAndFlush(e));
        } catch (DataIntegrityViolationException ex) {
            throw duplicado();
        }
    }

    @Override
    public CadastroLinha atualizar(UUID org, UUID id, UUID userId, long versionEsperada, Dados d) {
        TransportadoraEntity e = repo.findByIdAndOrganizationId(id, org)
                .orElseThrow(() -> LogisticsException.notFound(
                        "TRANSPORTADORA_NOT_FOUND", "Transportadora não encontrada"));
        if (e.getVersion() == null || e.getVersion() != versionEsperada) {
            throw LogisticsException.conflict("CONCURRENT_MODIFICATION", MSG_VERSAO);
        }
        aplicar(e, d, userId);
        try {
            return linha(repo.saveAndFlush(e));
        } catch (OptimisticLockingFailureException ex) {
            throw LogisticsException.conflict("CONCURRENT_MODIFICATION", MSG_VERSAO);
        } catch (DataIntegrityViolationException ex) {
            throw duplicado();
        }
    }

    private static LogisticsException duplicado() {
        return new LogisticsException("DUPLICATE_CNPJ", MSG_CNPJ_DUPLICADO, 409,
                java.util.List.of(new LogisticsException.FieldIssue("cnpj", MSG_CNPJ_DUPLICADO)));
    }

    private static void aplicar(TransportadoraEntity e, Dados d, UUID userId) {
        e.setName(d.razaoSocial());
        e.setLegalName(d.razaoSocial());
        e.setTradeName(d.nomeFantasia());
        e.setCnpj(d.cnpj());
        e.setPrimaryModal(d.modalPrincipal());
        e.setCountry(d.country());
        e.setState(d.state());
        e.setCity(d.city());
        e.setAddress(d.address());
        e.setContactName(d.commercialContact());
        e.setPhone(d.phone());
        e.setEmail(d.email());
        e.setWebsite(d.website());
        e.setStatus(d.status());
        e.setUpdatedBy(userId);
        e.setUpdatedAt(Instant.now());
    }

    private static CadastroLinha linha(TransportadoraEntity e) {
        Instant criado = e.getCreatedAt() != null ? e.getCreatedAt() : e.getUpdatedAt();
        return new CadastroLinha(e.getId(), e.getLegalName(), e.getTradeName(), e.getCnpj(),
                e.getPrimaryModal(), e.getCountry(), e.getState(), e.getCity(), e.getAddress(),
                e.getContactName(), e.getPhone(), e.getEmail(), e.getWebsite(), e.getStatus(),
                criado, e.getUpdatedAt(), e.getVersion() == null ? 0L : e.getVersion());
    }
}
