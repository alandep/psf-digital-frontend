package com.eip.modules.ai.application.extraction;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Dados cadastrais de uma empresa (cliente/importador) lidos de documento: cartao CNPJ, registro comercial, invoice,
 * proforma ou carta de apresentacao. Todos os campos opcionais; o que nao consta fica {@code null}. A IA so sugere.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record EmpresaExtracaoDto(
        String razaoSocial,
        String nomeFantasia,
        String taxId,
        String pais,
        String cidade,
        String endereco,
        String contatoNome,
        String email,
        String telefone,
        String website) {
}
