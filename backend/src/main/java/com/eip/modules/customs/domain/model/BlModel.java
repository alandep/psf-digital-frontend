package com.eip.modules.customs.domain.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/** Modelo de dominio do Bill of Lading (docs/bill-of-lading-contract.md). */
public final class BlModel {

    private BlModel() {
    }

    public record BillOfLading(UUID id, UUID organizationId, String number, BlType type, BlStatus status,
            String shipper, UUID consigneeId, String consignee, UUID notifyPartyId, String notifyParty,
            UUID vesselId, String vessel, String voyage, UUID carrierId, String portLoading, String portDischarge,
            String placeDelivery, List<String> containers, String description, BigDecimal grossWeight,
            BigDecimal measurement, String freightTerms, LocalDate issueDate, LocalDate shippedOnBoard,
            UUID exportId, String exportNumber, UUID invoiceId, String invoiceNumber, UUID dueId, String dueNumber, UUID embarqueId,
            String observations, int complianceScore, UUID createdBy, String createdByName,
            OffsetDateTime createdAt, OffsetDateTime updatedAt, long version) {
    }

    /** Campos editaveis, ja resolvidos contra os cadastros. */
    public record Header(String number, BlType type, String shipper, UUID consigneeId, String consignee,
            UUID notifyPartyId, String notifyParty, UUID vesselId, String vessel, String voyage, UUID carrierId,
            String portLoading, String portDischarge, String placeDelivery, List<String> containers,
            String description, BigDecimal grossWeight, BigDecimal measurement, String freightTerms,
            LocalDate issueDate, LocalDate shippedOnBoard, UUID exportId, UUID invoiceId, UUID dueId,
            UUID embarqueId, String observations) {
    }

    /** Dados da invoice usados na conferencia cruzada; {@code packingGrossWeight} e nulo sem packing list. */
    public record InvoiceFacts(UUID id, String number, UUID buyerId, String buyerName, String portOrigin,
            String portDestination, UUID exportId, UUID dueId, BigDecimal packingGrossWeight) {
    }

    public record Filter(String type, String status, LocalDate from, LocalDate to, String q) {
        public static Filter none() {
            return new Filter(null, null, null, null, null);
        }
    }

    public record Check(String name, String status, String message, String severity, String suggestion) {
    }

    public record Evaluation(List<Check> checks, int score, boolean criticalFail) {
    }

    public record Metrics(long totalBLs, long emitidos, long pendentes, long surrendered) {
    }

    public record Document(UUID id, UUID billOfLadingId, String kind, String documentType, String documentNumber,
            String status, String storageKey, String mimeType, Long sizeBytes, String fileName,
            String ocrSummaryJson, OffsetDateTime createdAt) {
    }

    public record Event(UUID id, String event, String details, String origin, String userName,
            OffsetDateTime createdAt) {
    }
}
