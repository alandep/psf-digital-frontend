package com.eip.modules.logistics.adapter.in.bff.dto.transportadora;

import java.time.Instant;

/**
 * Registration data returned by the detail and by POST/PUT. Same field names as
 * {@link TransportadoraCadastroRequest} plus the read-only identification and audit fields.
 * {@code cnpj} and {@code phone} are digits only; the UI applies the mask.
 */
public record TransportadoraCadastrais(
        String id,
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
        String status,
        Instant createdAt,
        Instant updatedAt,
        Long version) {
}
