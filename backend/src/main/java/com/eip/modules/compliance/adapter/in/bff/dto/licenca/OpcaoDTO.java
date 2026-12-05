package com.eip.modules.compliance.adapter.in.bff.dto.licenca;

import java.util.UUID;

/** Item de combo da tela de licencas ({@code id} + texto exibido). */
public record OpcaoDTO(UUID id, String nome) {
}
