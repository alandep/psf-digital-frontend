package com.eip.modules.customs.domain.port.out;

import java.util.List;

import com.eip.modules.customs.domain.model.DueModel.Attribute;
import com.eip.modules.customs.domain.model.DueModel.Document;
import com.eip.modules.customs.domain.model.DueModel.Due;
import com.eip.modules.customs.domain.model.DueModel.Evaluation;
import com.eip.modules.customs.domain.model.DueModel.Item;
import com.eip.modules.customs.domain.model.DueModel.Metrics;
import com.eip.modules.customs.domain.model.DueModel.Summary;

/** Renderizacao de PDFs da DU-E. */
public interface DuePdfPort {

    byte[] mirror(Due due, List<Item> items, List<Attribute> attributes, List<Document> documents,
            Evaluation evaluation);

    byte[] report(List<Summary> rows, Metrics metrics, String filterDescription, String organizationName);
}
