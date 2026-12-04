package com.eip.modules.logistics.adapter.in.bff.dto.transportadora;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Carrier registration (POST) and edition (PUT). The server removes any mask from
 * {@code cnpj} and {@code phone}, validates them (422) and persists digits only.
 * {@code version} is required on PUT (409 on mismatch) and ignored on POST.
 */
public record TransportadoraCadastroRequest(
        @NotBlank @Size(max = 200) String razaoSocial,
        @Size(max = 200) String nomeFantasia,
        @NotBlank String cnpj,
        @NotBlank String modalPrincipal,
        @NotBlank @Size(max = 80) String country,
        @Size(max = 80) String state,
        @Size(max = 120) String city,
        @Size(max = 300) String address,
        @Size(max = 160) String commercialContact,
        String phone,
        @Size(max = 200) String email,
        @Size(max = 300) String website,
        @NotBlank String status,
        Long version) {
}
