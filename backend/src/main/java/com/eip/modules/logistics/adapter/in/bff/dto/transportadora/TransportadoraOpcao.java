package com.eip.modules.logistics.adapter.in.bff.dto.transportadora;

/**
 * Light option for combos of other screens (embarque, bill of lading): reads the carrier
 * registration created in the carriers screen.
 *
 * @param nome nomeFantasia, or razaoSocial when there is no trade name
 */
public record TransportadoraOpcao(
        String id,
        String nome,
        String cnpj,
        String status) {
}
