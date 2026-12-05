package com.eip.modules.compliance.adapter.in.bff.dto.licenca;

import com.fasterxml.jackson.annotation.JsonInclude;

/** Registro de origem de uma verificacao ou pendencia, para a tela abrir (kind + id). */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record OrigemDTO(String kind, String id) {
}