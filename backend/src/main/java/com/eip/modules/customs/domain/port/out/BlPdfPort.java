package com.eip.modules.customs.domain.port.out;

import java.util.List;

import com.eip.modules.customs.domain.model.BlModel.BillOfLading;
import com.eip.modules.customs.domain.model.BlModel.Metrics;

/** Renderizacao da copia do BL (ingles) e do relatorio da lista (pt-BR). */
public interface BlPdfPort {

    byte[] billOfLadingPdf(BillOfLading bl);

    byte[] reportPdf(List<BillOfLading> rows, Metrics metrics, String filterDescription);
}
