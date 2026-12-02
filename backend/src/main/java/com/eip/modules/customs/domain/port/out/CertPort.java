package com.eip.modules.customs.domain.port.out;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

import com.eip.modules.customs.domain.model.CertModel.Cert;
import com.eip.modules.customs.domain.model.CertModel.Document;
import com.eip.modules.customs.domain.model.CertModel.Event;
import com.eip.modules.customs.domain.model.CertModel.Filter;
import com.eip.modules.customs.domain.model.CertModel.Header;
import com.eip.modules.customs.domain.model.CertModel.Options;
import com.eip.modules.customs.domain.model.CertModel.ReferenceData;
import com.eip.modules.customs.domain.model.CertModel.Requirement;
import com.eip.modules.customs.domain.model.CertStatus;
import com.eip.modules.customs.domain.model.CertTipo;

/** Persistencia e consultas aos cadastros para certificados (todas dentro de {@link #inTenant}). */
public interface CertPort {

    <T> T inTenant(UUID organizationId, Supplier<T> work);

    // certificados
    List<Cert> search(UUID org, Filter filter);

    Optional<Cert> find(UUID org, UUID id);

    /** Insere com numero gerado quando vazio; {@code DuplicateKeyException} se o numero ja existe. */
    Cert insert(UUID org, UUID userId, Header header, CertStatus status, UUID renewedFrom);

    boolean update(UUID org, UUID id, Header header, long expectedVersion);

    void setStatus(UUID org, UUID id, CertStatus status);

    void saveEvaluation(UUID org, UUID id, int score, String risk);

    Options options(UUID org);

    // cadastros (resolucao por SQL)
    Optional<ProductRef> product(UUID org, UUID id);

    Optional<String> customerName(UUID org, UUID id);

    boolean countryExists(String iso2);

    Optional<ExportRef> export(UUID org, UUID id);

    Optional<String> dueNumber(UUID org, UUID id);

    Optional<String> defaultExporterName(UUID org);

    ReferenceData reference(UUID org, Cert cert, LocalDate today);

    // exigencias
    List<Requirement> applicableRequirements(UUID org, String country, String ncm);

    Set<CertTipo> coveredTipos(UUID org, UUID exportId, UUID dueId, LocalDate today);

    List<Requirement> requirements(UUID org);

    Optional<Requirement> findRequirement(UUID org, UUID id);

    Requirement insertRequirement(UUID org, Requirement r);

    boolean updateRequirement(UUID org, UUID id, Requirement r);

    boolean deleteRequirement(UUID org, UUID id);

    // documentos e eventos
    List<Document> documents(UUID org, UUID certId);

    Document addRelatedDocument(UUID org, UUID certId, String type, String number, String entity);

    boolean deleteRelatedDocument(UUID org, UUID certId, UUID docId);

    List<Event> events(UUID org, UUID certId);

    void addEvent(UUID org, UUID certId, UUID userId, String event, String details);

    // arquivo do certificado + OCR (parte 2)
    Document addFile(UUID org, UUID certId, String storageKey, String mime, long size, String fileName,
            String ocrSummaryJson);

    void updateOcrSummary(UUID org, UUID docId, String ocrSummaryJson);

    void addEvent(UUID org, UUID certId, UUID userId, String event, String details, String origin);

    Optional<String[]> insight(UUID org, UUID certId);

    void saveInsight(UUID org, UUID certId, String payloadJson, String inputHash, String model);
    record ProductRef(String name, String ncm) {
    }

    record ExportRef(String reference, String legalEntityName) {
    }
}
