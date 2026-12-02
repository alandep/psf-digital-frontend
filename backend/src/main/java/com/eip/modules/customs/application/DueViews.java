package com.eip.modules.customs.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

/** DTOs do BFF da DU-E; nomes de campo casam com {@code src/types/due.ts}. */
public final class DueViews {

    private DueViews() {
    }

    /** Tipo DUE do frontend + campos extras (reference, numeroOficial, exportId, statusLabel, version). */
    public record DueView(String id, String dueNumber, String reference, String numeroOficial, String exportId,
            String status, String statusLabel, String exporterName, String exporterCnpj, String importerName,
            String destinationCountry, String productName, String ncm, BigDecimal quantity, String unit,
            BigDecimal totalValue, String currency, String incoterm, String portOrigin, String portDestination,
            String transportMode, String contractNumber, String invoiceNumber, int completionPercentage,
            int aiComplianceScore, int rejectionProbability, OffsetDateTime createdAt, OffsetDateTime updatedAt,
            OffsetDateTime lastSiscomexSync, String createdBy, int itemCount, long version) {
    }

    public record DueProductView(String id, String dueId, String productName, String ncm, BigDecimal quantity,
            String unit, BigDecimal unitPrice, BigDecimal totalValue, List<String> linkedLots,
            BigDecimal netWeight, BigDecimal grossWeight) {
        // Aliases usados pelo frontend (DueProduct).
        @com.fasterxml.jackson.annotation.JsonProperty("netWeightKg")
        public BigDecimal netWeightKg() {
            return netWeight;
        }

        @com.fasterxml.jackson.annotation.JsonProperty("grossWeightKg")
        public BigDecimal grossWeightKg() {
            return grossWeight;
        }

    }

    public record DueAttributeView(String id, String dueId, String ncm, String attributeName,
            String attributeValue, boolean required, boolean aiSuggested, int aiConfidence, String source) {
    }

    /** {@code status} em minusculas (valid|expired|pending|missing), como em DueDocument do frontend. */
    public record DueDocumentView(String id, String dueId, String documentId, String documentType,
            String documentNumber, String status, LocalDate issueDate, OffsetDateTime linkedAt, Integer ocrScore) {
    }

    public record DueValidationView(String id, String dueId, String checkName, String status, String severity,
            String message, String suggestion) {
    }

    public record DueTimelineView(String id, String dueId, String status, String statusLabel, OffsetDateTime date,
            String user, String integration, String observations) {
    }

    public record DueAuditView(String id, String dueId, String action, String user, OffsetDateTime timestamp,
            String details, String ip) {
    }

    public record DueMetricsView(long totalDues, long draftCount, long sentCount, long approvedCount,
            long rejectedCount, int avgComplianceScore) {
        // Aliases usados pelo frontend (DueMetrics).
        @com.fasterxml.jackson.annotation.JsonProperty("total")
        public long total() {
            return totalDues;
        }

        @com.fasterxml.jackson.annotation.JsonProperty("rascunhos")
        public long rascunhos() {
            return draftCount;
        }

        @com.fasterxml.jackson.annotation.JsonProperty("enviadas")
        public long enviadas() {
            return sentCount;
        }

        @com.fasterxml.jackson.annotation.JsonProperty("aprovadas")
        public long aprovadas() {
            return approvedCount;
        }

        @com.fasterxml.jackson.annotation.JsonProperty("rejeitadas")
        public long rejeitadas() {
            return rejectedCount;
        }

        @com.fasterxml.jackson.annotation.JsonProperty("scoreMedio")
        public int scoreMedio() {
            return avgComplianceScore;
        }

    }

    public record StatusOption(String value, String label) {
    }

    public record DueOptionsView(List<String> exportadores, List<String> paises, List<String> produtos,
            List<String> portos, List<StatusOption> status) {
    }

    // --- etapa B: documentos/OCR, IA, Siscomex ---

    /** {@code valorSugerido} e texto (campos escalares) ou lista de itens (campo {@code itens}). */
    public record OcrSuggestionView(String campo, String valorAtual, Object valorSugerido, int confianca) {
    }

    public record OcrView(int score, boolean needsReview, List<String> discrepancies,
            List<OcrSuggestionView> sugestoes) {
    }

    /** {@code ocr} e nulo para tipos de documento sem OCR. */
    public record DocumentUploadView(DueDocumentView documento, OcrView ocr) {
    }

    public record DownloadView(String url, OffsetDateTime expiresAt) {
    }

    public record AiSuggestionView(String field, String suggestion, String reason, String source, int confidence,
            String impact) {
    }

    /** Conteudo persistido em {@code due_ai_insight.payload}. */
    public record InsightPayload(int complianceScore, int rejectionProbability, int rejectionAdjustment,
            List<String> bottlenecks, List<AiSuggestionView> suggestions, String executiveSummary) {
    }

    public record InsightView(int complianceScore, int rejectionProbability, List<String> bottlenecks,
            List<AiSuggestionView> suggestions, String executiveSummary, String model, OffsetDateTime generatedAt,
            boolean cached) {
    }

    // --- comandos (entrada) ---

    public record ApplySuggestionsCommand(List<String> campos) {
    }

    public record SyncCommand(String numeroOficial) {
    }


    public record DueCommand(String exporterName, String exporterCnpj, String importerName,
            String destinationCountry, String portOrigin, String portDestination, String incoterm,
            String transportMode, String contractNumber, String invoiceNumber, String currency,
            BigDecimal totalValue, Long version) {
    }

    public record ItemCommand(String productName, String ncm, BigDecimal quantity, String unit,
            BigDecimal unitPrice, BigDecimal totalValue, @com.fasterxml.jackson.annotation.JsonAlias("netWeightKg") BigDecimal netWeight,
            @com.fasterxml.jackson.annotation.JsonAlias("grossWeightKg") BigDecimal grossWeight,
            List<String> linkedLots) {
    }

    public record AttributeCommand(String ncm, String attributeName, String attributeValue, Boolean required,
            Boolean aiSuggested, Integer aiConfidence, String source) {
    }

    public record StatusCommand(String status, String numeroOficial, String observacao) {
    }
}
