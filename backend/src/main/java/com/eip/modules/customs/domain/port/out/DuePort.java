package com.eip.modules.customs.domain.port.out;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import com.eip.modules.customs.domain.model.DueModel.Attribute;
import com.eip.modules.customs.domain.model.DueModel.Document;
import com.eip.modules.customs.domain.model.DueModel.DocumentRecord;
import com.eip.modules.customs.domain.model.DueModel.Insight;
import com.eip.modules.customs.domain.model.DueModel.Due;
import com.eip.modules.customs.domain.model.DueModel.Event;
import com.eip.modules.customs.domain.model.DueModel.ExportSeed;
import com.eip.modules.customs.domain.model.DueModel.Filter;
import com.eip.modules.customs.domain.model.DueModel.Header;
import com.eip.modules.customs.domain.model.DueModel.Item;
import com.eip.modules.customs.domain.model.DueModel.Metrics;
import com.eip.modules.customs.domain.model.DueModel.Options;
import com.eip.modules.customs.domain.model.DueModel.Summary;

/** Persistencia da DU-E (tenant-scoped, RLS). Todas as chamadas devem ocorrer dentro de {@link #inTenant}. */
public interface DuePort {

    /** Executa o trabalho numa unica transacao com {@code app.current_organization} definido. */
    <T> T inTenant(UUID organizationId, Supplier<T> work);

    String nextReference(UUID organizationId);

    Due insert(UUID organizationId, UUID userId, UUID exportId, String reference, Header header);

    Optional<Due> find(UUID organizationId, UUID id);

    /** Atualiza cabecalho/status/numero oficial com bloqueio otimista; {@code false} se a versao divergiu. */
    boolean update(Due due, Header header, long expectedVersion);

    void saveEvaluation(UUID organizationId, UUID id, int score, int rejection, int completion);

    void touch(UUID organizationId, UUID id);

    List<Summary> search(UUID organizationId, Filter filter);

    Metrics metrics(UUID organizationId);

    Options options(UUID organizationId);

    List<Item> items(UUID organizationId, UUID dueId);

    void replaceItems(UUID organizationId, UUID dueId, List<Item> items);

    List<Attribute> attributes(UUID organizationId, UUID dueId);

    void replaceAttributes(UUID organizationId, UUID dueId, List<Attribute> attributes);

    List<Document> documents(UUID organizationId, UUID dueId);

    List<DocumentRecord> documentRecords(UUID organizationId, UUID dueId);

    void addDocument(UUID organizationId, UUID dueId, UUID id, UUID documentId, String docType, String docNumber,
            LocalDate issueDate, String status, Integer ocrScore, String summaryJson);

    void updateDocument(UUID organizationId, UUID id, String docNumber, LocalDate issueDate, String status,
            Integer ocrScore, String summaryJson);

    void updateDocumentSummary(UUID organizationId, UUID id, String summaryJson);

    /** Grava o JSON oficial do Siscomex, {@code last_siscomex_sync = now()} e o numero oficial. */
    void saveSnapshot(UUID organizationId, UUID id, String snapshotJson, String numeroOficial);

    Optional<Insight> insight(UUID organizationId, UUID dueId);

    void saveInsight(UUID organizationId, UUID dueId, String payloadJson, String inputHash, String model);

    void addEvent(Event event);

    List<Event> events(UUID organizationId, UUID dueId, boolean onlyStatus);

    /** Razao social e CNPJ da legal_entity da organizacao. */
    Optional<Header> exporterDefaults(UUID organizationId);

    Optional<ExportSeed> exportSeed(UUID organizationId, UUID exportId);

    String userName(UUID userId);
}
