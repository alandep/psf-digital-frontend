package com.eip.modules.customs.domain.port.out;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import com.eip.modules.customs.domain.model.ReModel;
import com.eip.modules.customs.domain.model.ReModel.Document;
import com.eip.modules.customs.domain.model.ReModel.Event;
import com.eip.modules.customs.domain.model.ReModel.Filter;
import com.eip.modules.customs.domain.model.ReModel.Header;
import com.eip.modules.customs.domain.model.ReModel.Item;
import com.eip.modules.customs.domain.model.ReModel.Metrics;
import com.eip.modules.customs.domain.model.ReModel.Options;
import com.eip.modules.customs.domain.model.ReModel.Re;
import com.eip.modules.customs.domain.model.ReModel.ReferenceData;
import com.eip.modules.customs.domain.model.ReStatus;

/** Persistencia e consultas de cadastros do RE. Toda chamada deve estar dentro de {@link #inTenant}. */
public interface RePort {

    <T> T inTenant(UUID organizationId, Supplier<T> work);

    /** Insere o RE manual (status PENDENTE) e devolve o registro gravado. */
    Re insertManual(UUID organizationId, UUID userId, Header header);

    /** Insere o RE importado (status IMPORTADO, imported_at = now) com a origem informada. */
    Re insertImported(UUID organizationId, UUID userId, Header header, String originalSource);

    boolean reNumberExists(UUID organizationId, String reNumber);

    void addDocument(UUID organizationId, UUID reId, String docType, String docNumber, String status,
            String storageKey, String ocrSummaryJson);

    /** Vincula a DU-E e marca o RE como CONVERTIDO. */
    void linkDue(UUID organizationId, UUID reId, UUID dueId);

    Optional<ReModel.Insight> insight(UUID organizationId, UUID reId);

    void saveInsight(UUID organizationId, UUID reId, String payloadJson, String inputHash, String model);

    Optional<Re> find(UUID organizationId, UUID id);

    /** Atualiza o cabecalho com controle de versao; false se a versao nao confere. */
    boolean update(UUID organizationId, UUID id, Header header, ReStatus status, long expectedVersion);

    void saveEvaluation(UUID organizationId, UUID id, ReStatus status, int migrationScore, int consistencyScore);

    void setStatus(UUID organizationId, UUID id, ReStatus status);

    List<Re> search(UUID organizationId, Filter filter);

    Metrics metrics(UUID organizationId);

    Options options(UUID organizationId);

    List<Item> items(UUID organizationId, UUID reId);

    void replaceItems(UUID organizationId, UUID reId, List<Item> items);

    List<Document> documents(UUID organizationId, UUID reId);

    List<Event> events(UUID organizationId, UUID reId);

    void addEvent(UUID organizationId, UUID reId, UUID userId, String event, String details);

    /** Consulta legal_entity, CRM, country, porto_referencia/porto e ncm_classification. */
    ReferenceData referenceData(UUID organizationId, Re re, List<Item> items);

    String organizationName(UUID organizationId);
}
