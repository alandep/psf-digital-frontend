package com.eip.modules.logistics.adapter.in.bff.dto.container;

import java.util.Map;

import com.eip.modules.logistics.domain.model.ContainerStatus;

/**
 * Chips de status: contagem por status sobre o conjunto filtrado sem o filtro de status. A soma de
 * {@code porStatus} e igual a {@code todos}; todos os oito status estao presentes (zero quando nao ha container).
 */
public record ContainerChipsDTO(long todos, Map<ContainerStatus, Long> porStatus) {
}
