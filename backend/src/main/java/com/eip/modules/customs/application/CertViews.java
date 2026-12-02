package com.eip.modules.customs.application;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/** DTOs do BFF de certificados (nomes de src/types/certificados-exportacao.ts; enums sem acento). */
public final class CertViews {

    private CertViews() {
    }

    public record CertView(String id, String certificateNumber, String tipo, String tipoLabel, String status,
            String statusLabel, String productId, String productName, String ncm, String destinationCountry,
            String exporterName, String importerId, String importerName, String issuingAuthority,
            LocalDate issueDate, LocalDate expiryDate, String exportId, String dueId, String linkedExportId,
            String linkedLoteNumber, String linkedDueNumber, int aiComplianceScore, String rejectionRisk,
            String notes, String renewedFrom, OffsetDateTime createdAt, OffsetDateTime updatedAt, long version) {
    }

    /** Corpo de POST/PUT. Nomes enviados sao ignorados quando ha id correspondente. */
    public record CertCommand(String certificateNumber, String tipo, String productId, String productName,
            String ncm, String destinationCountry, String exporterName, String importerId, String importerName,
            String issuingAuthority, LocalDate issueDate, LocalDate expiryDate, String exportId, String dueId,
            String lotNumber, String notes, Long version) {
    }

    public record CertMetricsView(long totalCertificates, long validCount, long expiredCount, long pendingCount,
            long expiringSoonCount, int avgComplianceScore) {
    }

    public record Option(String value, String label) {
    }

    public record CertOptionsView(List<Option> tipos, List<Option> status, List<Option> orgaos,
            List<String> paises, List<String> produtos) {
    }

    public record CertValidationView(String id, String certificateId, String checkName, String status,
            String message, String severity) {
    }

    public record CertTimelineView(String id, String certificateId, String event, OffsetDateTime date, String user,
            String origin, String observations) {
    }

    public record CertRelatedDocView(String id, String certificateId, String documentType, String documentNumber,
            String entity, String kind, String fileName) {
    }

    public record CountryRequirementView(String id, String country, String productName, String ncm,
            String certificateType, String level, String issuingAuthority, int estimatedProcessingDays,
            int validityMonths, String notes, String source, boolean global, boolean atendida) {
    }

    public record RequirementCommand(String country, String ncmPrefix, String tipo, String level,
            String issuingAuthority, Integer estimatedProcessingDays, Integer validityMonths, String notes,
            String source) {
    }

    public record StatusCommand(String status, String observacao) {
    }

    public record RelatedDocCommand(String documentType, String documentNumber, String entity) {
    }

    public record IdRef(UUID id) {
    }
}
