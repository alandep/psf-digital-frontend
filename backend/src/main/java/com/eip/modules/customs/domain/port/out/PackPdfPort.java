package com.eip.modules.customs.domain.port.out;

import java.util.List;

import com.eip.modules.customs.domain.model.PackModel.Item;
import com.eip.modules.customs.domain.model.PackModel.Metrics;
import com.eip.modules.customs.domain.model.PackModel.PackingList;

/** Renderizacao da packing list (ingles) e do relatorio da lista (pt-BR). */
public interface PackPdfPort {

    byte[] packingListPdf(PackingList pl, List<Item> items);

    byte[] reportPdf(List<PackingList> rows, Metrics metrics, String filterDescription);
}
