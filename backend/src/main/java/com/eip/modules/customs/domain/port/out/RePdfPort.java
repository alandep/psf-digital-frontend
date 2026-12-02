package com.eip.modules.customs.domain.port.out;

import java.util.List;

import com.eip.modules.customs.domain.model.ReModel.Divergence;
import com.eip.modules.customs.domain.model.ReModel.Document;
import com.eip.modules.customs.domain.model.ReModel.Item;
import com.eip.modules.customs.domain.model.ReModel.Metrics;
import com.eip.modules.customs.domain.model.ReModel.Re;

/** Renderizacao de PDFs do RE. */
public interface RePdfPort {

    byte[] mirror(Re re, List<Item> items, List<Document> documents, List<Divergence> divergences);

    byte[] report(List<Re> rows, Metrics metrics, String filterDescription, String organizationName);
}
