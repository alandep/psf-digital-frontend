package com.eip.modules.logistics.adapter.in.bff.dto.navio;

import java.util.List;

/** Pagina da lista de navios (page base 0). */
public record NavioPaginaDTO(List<NavioResumoDTO> content, int page, int size, long totalElements) {
}