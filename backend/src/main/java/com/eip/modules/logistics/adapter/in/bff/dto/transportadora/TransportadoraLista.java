package com.eip.modules.logistics.adapter.in.bff.dto.transportadora;

import java.util.List;

/**
 * Page of the carriers list. {@code page} is 0-based; default {@code size} 20, maximum 100.
 */
public record TransportadoraLista(
        List<TransportadoraListaItem> items,
        int page,
        int size,
        long totalElements) {
}
