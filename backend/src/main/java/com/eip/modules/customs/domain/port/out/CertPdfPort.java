package com.eip.modules.customs.domain.port.out;

import java.util.List;

import com.eip.modules.customs.domain.model.CertModel.Cert;
import com.eip.modules.customs.domain.model.CertModel.Check;
import com.eip.modules.customs.domain.model.CertModel.Document;
import com.eip.modules.customs.domain.model.CertModel.Metrics;

/** Renderizacao de PDFs dos certificados. */
public interface CertPdfPort {

    byte[] detail(Cert cert, String effectiveStatusLabel, List<Check> checks, List<Document> documents);

    byte[] report(List<Cert> rows, Metrics metrics, String filterDescription);
}
