package com.eip.modules.logistics.adapter.in.bff.dto.porto;

import java.util.List;

/** Page of the ports list. */
public record PortoLista(List<PortoListaItem> items, long total, int page, int size) {
}
