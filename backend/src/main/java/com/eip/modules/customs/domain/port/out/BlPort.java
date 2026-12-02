package com.eip.modules.customs.domain.port.out;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import com.eip.modules.customs.domain.model.BlModel.BillOfLading;
import com.eip.modules.customs.domain.model.BlModel.Document;
import com.eip.modules.customs.domain.model.BlModel.Event;
import com.eip.modules.customs.domain.model.BlModel.Filter;
import com.eip.modules.customs.domain.model.BlModel.Header;
import com.eip.modules.customs.domain.model.BlModel.InvoiceFacts;
import com.eip.modules.customs.domain.model.BlStatus;

/** Porta de persistencia do Bill of Lading e leitura dos cadastros relacionados (somente leitura). */
public interface BlPort {

    <T> T inTenant(UUID organizationId, Supplier<T> work);

    List<BillOfLading> search(UUID org, Filter f);

    Optional<BillOfLading> find(UUID org, UUID id);

    BillOfLading insert(UUID org, UUID userId, Header h, BlStatus status);

    boolean update(UUID org, UUID id, Header h, long expectedVersion);

    void setStatus(UUID org, UUID id, BlStatus status);

    void saveScore(UUID org, UUID id, int score);

    List<Document> documents(UUID org, UUID id);

    List<Event> events(UUID org, UUID id);

    void addEvent(UUID org, UUID id, UUID userId, String event, String details);

    // ---- arquivo + OCR e IA (parte 2)

    Document addFile(UUID org, UUID id, String storageKey, String mime, long size, String fileName,
            String ocrSummaryJson);

    void updateOcrSummary(UUID org, UUID docId, String ocrSummaryJson);

    void addEvent(UUID org, UUID id, UUID userId, String event, String details, String origin);

    /** {payload, inputHash, model, generatedAt} ou vazio. */
    Optional<String[]> insight(UUID org, UUID id);

    void saveInsight(UUID org, UUID id, String payloadJson, String inputHash, String model);

    /** Nomes do cadastro para casar o texto lido pelo OCR. */
    List<Named> registry(UUID org, RegistryKind kind);

    enum RegistryKind {
        /** customer. */
        CUSTOMER,
        /** legal_entity (razao social). */
        LEGAL_ENTITY,
        /** navio. */
        VESSEL,
        /** porto_referencia e porto. */
        PORT
    }

    record Named(UUID id, String name) {
    }

    // ---- cadastros (SQL proprio, somente leitura)

    Optional<String> customer(UUID org, UUID id);

    Optional<String> vessel(UUID org, UUID id);

    Optional<String> carrier(UUID org, UUID id);

    Optional<String> exportRef(UUID org, UUID id);

    Optional<String> dueRef(UUID org, UUID id);

    Optional<String> embarqueRef(UUID org, UUID id);

    Optional<String> defaultShipper(UUID org);

    /** Porto (nome, codigo ou "Nome (CODIGO)") existe em porto_referencia ou porto da organizacao. */
    boolean portExists(UUID org, String name);

    Optional<InvoiceFacts> invoiceFacts(UUID org, UUID invoiceId);
}
