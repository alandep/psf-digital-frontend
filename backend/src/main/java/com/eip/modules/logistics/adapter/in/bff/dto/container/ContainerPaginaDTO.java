package com.eip.modules.logistics.adapter.in.bff.dto.container;

import java.util.List;

/** Pagina da lista de containers (tamanho padrao 20, maximo 100). */
public record ContainerPaginaDTO(List<ContainerResumoDTO> content, int page, int size, long totalElements) {
}
