package com.eip.modules.customs.domain.model;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/** Modelo de dominio dos certificados de exportacao (docs/certificados-contract.md). */
public final class CertModel {

    private CertModel() {
    }

    /** Certificado completo como persistido (status e o gravado; VENCIDO e calculado por {@link #effectiveStatus}). */
    public record Cert(UUID id, UUID organizationId, String certificateNumber, CertTipo tipo, CertStatus status,
            UUID productId, String productName, String ncm, String destinationCountry, String exporterName,
            UUID importerId, String importerName, String issuingAuthority, LocalDate issueDate,
            LocalDate expiryDate, UUID exportId, UUID dueId, String lotNumber, Integer complianceScore,
            String rejectionRisk, String notes, UUID renewedFrom, UUID createdBy, OffsetDateTime createdAt,
            OffsetDateTime updatedAt, long version, String exportReference, String dueNumber) {

        public CertStatus effectiveStatus(LocalDate today) {
            return CertStatus.effective(status, expiryDate, today);
        }
    }

    /** Dados editaveis ja resolvidos contra os cadastros. */
    public record Header(CertTipo tipo, String certificateNumber, UUID productId, String productName, String ncm,
            String destinationCountry, String exporterName, UUID importerId, String importerName,
            String issuingAuthority, LocalDate issueDate, LocalDate expiryDate, UUID exportId, UUID dueId,
            String lotNumber, String notes) {
    }

    public record Filter(String tipo, String status, String country, String product, String authority,
            LocalDate expiryFrom, LocalDate expiryTo, String q) {
        public static Filter none() {
            return new Filter(null, null, null, null, null, null, null, null);
        }
    }

    public record Check(String name, String status, String message, String severity) {
    }

    public record Evaluation(List<Check> checks, int score, String risk) {
    }

    /** Fatos dos cadastros usados pelo validador. */
    public record ReferenceData(boolean productKnown, boolean importerKnown, boolean countryKnown, boolean hasFile,
            List<String> missingMandatory) {
    }

    public record Requirement(UUID id, UUID organizationId, String country, String ncmPrefix, CertTipo tipo,
            String level, String issuingAuthority, Integer estimatedProcessingDays, Integer validityMonths,
            String notes, String source) {
        public boolean global() {
            return organizationId == null;
        }
    }

    public record Document(UUID id, UUID certificateId, String kind, String documentType, String documentNumber,
            String entity, String storageKey, String mimeType, Long sizeBytes, String fileName,
            String ocrSummaryJson, OffsetDateTime createdAt) {
    }

    public record Event(UUID id, String event, String details, String origin, String userName,
            OffsetDateTime createdAt) {
    }

    public record Metrics(long total, long valid, long expired, long pending, long expiringSoon,
            int avgComplianceScore) {
    }

    public record Options(List<String> countries, List<String> products) {
    }
}
