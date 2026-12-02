package com.eip.modules.customs.domain.port.out;

import java.util.List;

import com.eip.modules.customs.domain.model.InvModel.Invoice;
import com.eip.modules.customs.domain.model.InvModel.Item;
import com.eip.modules.customs.domain.model.InvModel.Metrics;

/** Renderizacao de PDF e DOCX da invoice (em ingles) e dos relatorios (pt-BR). */
public interface InvPdfPort {

    byte[] invoicePdf(Invoice inv, List<Item> items);

    byte[] invoiceDocx(Invoice inv, List<Item> items);

    byte[] reportPdf(List<Invoice> rows, Metrics metrics, String filterDescription);

    byte[] reportDocx(List<Invoice> rows, Metrics metrics, String filterDescription);
}
