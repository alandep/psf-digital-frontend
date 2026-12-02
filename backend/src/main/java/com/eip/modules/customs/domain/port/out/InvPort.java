package com.eip.modules.customs.domain.port.out;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import com.eip.modules.customs.domain.model.InvModel.Document;
import com.eip.modules.customs.domain.model.InvModel.Event;
import com.eip.modules.customs.domain.model.InvModel.ExportSeed;
import com.eip.modules.customs.domain.model.InvModel.Filter;
import com.eip.modules.customs.domain.model.InvModel.Header;
import com.eip.modules.customs.domain.model.InvModel.Invoice;
import com.eip.modules.customs.domain.model.InvModel.Item;
import com.eip.modules.customs.domain.model.InvModel.Options;
import com.eip.modules.customs.domain.model.InvModel.ReferenceData;
import com.eip.modules.customs.domain.model.InvModel.Totals;
import com.eip.modules.customs.domain.model.InvStatus;

/** Porta de persistencia e cadastros da Commercial Invoice. Toda chamada ocorre dentro de {@link #inTenant}. */
public interface InvPort {

    <T> T inTenant(UUID organizationId, Supplier<T> work);

    List<Invoice> search(UUID org, Filter f);

    Optional<Invoice> find(UUID org, UUID id);

    Invoice insert(UUID org, UUID userId, Header h, InvStatus status);

    /** Atualiza o cabecalho e o status; falso se a versao divergiu. */
    boolean update(UUID org, UUID id, Header h, InvStatus status, long expectedVersion);

    void setStatus(UUID org, UUID id, InvStatus status);

    void saveTotals(UUID org, UUID id, Totals t);

    void saveEvaluation(UUID org, UUID id, int score, int rejectionProbability, int completion);

    Options options(UUID org);

    // itens
    List<Item> items(UUID org, UUID invoiceId);

    void replaceItems(UUID org, UUID invoiceId, List<Item> items);

    // cadastros
    Optional<ProductRef> product(UUID org, UUID id);

    Optional<BuyerRef> buyer(UUID org, UUID id);

    boolean countryExists(String iso2);

    Optional<ExportRef> export(UUID org, UUID id);

    Optional<String> dueNumber(UUID org, UUID id);

    Optional<ExporterRef> defaultExporter(UUID org);

    Optional<ExportSeed> exportSeed(UUID org, UUID exportId);

    ReferenceData reference(UUID org, Invoice inv);

    // documentos e eventos
    List<Document> documents(UUID org, UUID invoiceId);

    Document addRelatedDocument(UUID org, UUID invoiceId, String type, String number, String status);

    boolean deleteRelatedDocument(UUID org, UUID invoiceId, UUID docId);

    List<Event> events(UUID org, UUID invoiceId);

    void addEvent(UUID org, UUID invoiceId, UUID userId, String event, String details);

    // arquivo + OCR e IA (parte 2)
    Document addFile(UUID org, UUID invoiceId, String storageKey, String mime, long size, String fileName,
            String ocrSummaryJson);

    void updateOcrSummary(UUID org, UUID docId, String ocrSummaryJson);

    void addEvent(UUID org, UUID invoiceId, UUID userId, String event, String details, String origin);

    Optional<String[]> insight(UUID org, UUID invoiceId);

    void saveInsight(UUID org, UUID invoiceId, String payloadJson, String inputHash, String model);

    record ProductRef(String name, String description, String ncm) {
    }

    record BuyerRef(String name, String address, String country) {
    }

    record ExportRef(String reference, String exporterName, String exporterCnpj) {
    }

    record ExporterRef(String name, String cnpj) {
    }
}
