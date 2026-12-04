package com.eip.modules.logistics.domain.port.out;

import java.util.Optional;
import java.util.UUID;

import com.eip.modules.logistics.domain.port.out.TransportadoraConsultaPort.CadastroLinha;

/**
 * Outbound port: write side of the carrier registration. Every method is scoped to the tenant.
 * Implementations translate a concurrent version change and a duplicated CNPJ into a 409
 * {@code LogisticsException}.
 */
public interface TransportadoraCadastroPort {

    /** Validated and normalized registration data ({@code cnpj} and {@code phone} digits only). */
    record Dados(
            String razaoSocial,
            String nomeFantasia,
            String cnpj,
            String modalPrincipal,
            String country,
            String state,
            String city,
            String address,
            String commercialContact,
            String phone,
            String email,
            String website,
            String status) {
    }

    Optional<CadastroLinha> buscar(UUID org, UUID id);

    boolean cnpjExiste(UUID org, String cnpj, UUID excetoId);

    CadastroLinha criar(UUID org, UUID userId, Dados dados);

    /** Updates the row; {@code versionEsperada} is the version the client read. */
    CadastroLinha atualizar(UUID org, UUID id, UUID userId, long versionEsperada, Dados dados);
}
