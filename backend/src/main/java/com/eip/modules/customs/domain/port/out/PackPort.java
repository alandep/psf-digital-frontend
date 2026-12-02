package com.eip.modules.customs.domain.port.out;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import com.eip.modules.customs.domain.model.PackModel.Document;
import com.eip.modules.customs.domain.model.PackModel.Event;
import com.eip.modules.customs.domain.model.PackModel.Filter;
import com.eip.modules.customs.domain.model.PackModel.Header;
import com.eip.modules.customs.domain.model.PackModel.InvoiceFacts;
import com.eip.modules.customs.domain.model.PackModel.InvoiceSeed;
import com.eip.modules.customs.domain.model.PackModel.Item;
import com.eip.modules.customs.domain.model.PackModel.Options;
import com.eip.modules.customs.domain.model.PackModel.PackingList;
import com.eip.modules.customs.domain.model.PackModel.Totals;
import com.eip.modules.customs.domain.model.PackStatus;

/** Porta de persistencia da Packing List; todas as operacoes rodam dentro de {@link #inTenant}. */
public interface PackPort {

    <T> T inTenant(UUID organizationId, Supplier<T> work);

    List<PackingList> search(UUID org, Filter f);

    Optional<PackingList> find(UUID org, UUID id);

    PackingList insert(UUID org, UUID userId, Header h, PackStatus status);

    boolean update(UUID org, UUID id, Header h, PackStatus status, long expectedVersion);

    void setStatus(UUID org, UUID id, PackStatus status);

    void setEmbarque(UUID org, UUID id, UUID embarqueId);

    void saveTotals(UUID org, UUID id, Totals t, InvoiceFacts invoice, java.math.BigDecimal discrepancy,
            int completeness);

    Options options(UUID org);

    List<Item> items(UUID org, UUID id);

    void replaceItems(UUID org, UUID id, List<Item> items);

    Optional<ProductRef> product(UUID org, UUID id);

    Optional<BuyerRef> buyer(UUID org, UUID id);

    boolean countryExists(String iso2);

    /** Numero da referencia do embarque da organizacao. */
    Optional<String> embarque(UUID org, UUID id);

    Optional<ExporterRef> defaultExporter(UUID org);

    /** Pesos e linhas da invoice (leitura por SQL de commercial_invoice e commercial_invoice_item). */
    Optional<InvoiceFacts> invoiceFacts(UUID org, UUID invoiceId);

    Optional<InvoiceSeed> invoiceSeed(UUID org, UUID invoiceId);

    boolean invoiceHasPackingList(UUID org, UUID invoiceId, UUID exceptId);

    List<Document> documents(UUID org, UUID id);

    List<Event> events(UUID org, UUID id);

    void addEvent(UUID org, UUID id, UUID userId, String event, String details);

    // arquivo + OCR e IA (parte 2)
    Document addFile(UUID org, UUID id, String storageKey, String mime, long size, String fileName,
            String ocrSummaryJson);

    void updateOcrSummary(UUID org, UUID docId, String ocrSummaryJson);

    void addEvent(UUID org, UUID id, UUID userId, String event, String details, String origin);

    /** {payload, inputHash, model, generatedAt} ou vazio. */
    Optional<String[]> insight(UUID org, UUID id);

    void saveInsight(UUID org, UUID id, String payloadJson, String inputHash, String model);

    record ProductRef(String name, String description, String ncm) {
    }

    record BuyerRef(String name, String country) {
    }

    record ExporterRef(String name, String cnpj) {
    }
}
