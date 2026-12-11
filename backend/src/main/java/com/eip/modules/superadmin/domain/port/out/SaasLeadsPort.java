package com.eip.modules.superadmin.domain.port.out;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Leads comerciais da plataforma ({@code saas_lead}, global) e dados de origem para a sincronizacao. */
public interface SaasLeadsPort {

    record Lead(UUID id, String nome, String empresa, String email, String telefone, String cnpj, String canal, String origem,
            String campanha, String mensagem, String status, String motivoPerda, String notas, UUID organizationId,
            OffsetDateTime trialEm, OffsetDateTime clienteEm, OffsetDateTime criadoEm, OffsetDateTime atualizadoEm) {
    }

    record Filtro(String q, String status, String canal, String origem, OffsetDateTime desde) {
    }

    /** Situacao comercial de um Tenant (lida pelo papel de relatorios). */
    record Tenant(UUID orgId, String nome, String emailDono, String nomeDono, String telefoneDono, String cnpj,
            OffsetDateTime criadoEm, OffsetDateTime trialEm, OffsetDateTime clienteEm, String statusAssinatura) {
    }

    record Novo(String nome, String empresa, String email, String telefone, String cnpj, String canal, String origem,
            String campanha, String mensagem, String status, UUID organizationId, OffsetDateTime trialEm,
            OffsetDateTime clienteEm, OffsetDateTime criadoEm) {
    }

    List<Lead> listar(Filtro f, int limite);

    Optional<Lead> porId(UUID id);

    Optional<Lead> porEmail(String email);

    UUID inserir(Novo n, UUID usuario);

    void atualizarDados(UUID id, String nome, String empresa, String telefone, String cnpj, String canal, String origem,
            String notas, UUID usuario);

    void atualizarStatus(UUID id, String status, String motivoPerda, UUID usuario);

    /** Copia solicitacoes de demonstracao ainda sem lead (por e-mail). */
    int importarDemonstracoes();

    List<Tenant> tenants();

    /** Vincula o lead ao Tenant e grava as datas de trial/cliente; status so e alterado quando informado. */
    void sincronizar(UUID id, UUID orgId, OffsetDateTime trialEm, OffsetDateTime clienteEm, String status);
}
