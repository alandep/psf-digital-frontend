package com.eip.modules.customs.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonAlias;

/** DTOs do Bill of Lading (nomes de src/types/bill-of-lading.ts + campos extras). */
public final class BlViews {

    private BlViews() {
    }

    public record BillOfLadingView(String id, String blNumber, String type, String typeLabel, String shipper,
            String consigneeId, String consignee, String notifyPartyId, String notifyParty, String vesselId,
            String vessel, String voyage, String carrierId, String portLoading, String portDischarge,
            String placeDelivery, List<String> containers, String description, BigDecimal grossWeight,
            BigDecimal measurement, String freightTerms, String status, String statusLabel, LocalDate issueDate,
            LocalDate shippedOnBoard, String linkedExportId, String linkedExportNumber, String linkedInvoiceId,
            String linkedInvoiceNumber, String linkedDueId, String linkedDueNumber, String linkedEmbarqueId,
            int complianceScore,
            OffsetDateTime createdAt, OffsetDateTime updatedAt, String createdBy, String observations,
            long version) {
    }

    public record ValidationView(String id, String blId, String checkName, String status, String severity,
            String message, String suggestion) {
    }

    public record TimelineView(String id, String blId, String event, OffsetDateTime date, String user,
            String details) {
    }

    public record DocumentView(String id, String blId, String documentType, String documentNumber, String status,
            String kind, String fileName, String mime, Long sizeBytes) {
    }

    public record MetricsView(long totalBLs, long emitidos, long pendentes, long surrendered) {
    }

    public record Option(String value, String label) {
    }

    public record OptionsView(List<Option> types, List<Option> statuses, List<Option> freightTerms) {
    }

    /** Comando de criacao/edicao; ids resolvem nomes no backend. */
    public record BlCommand(String blNumber, String type, String shipper, String consigneeId, String consignee,
            String notifyPartyId, String notifyParty, String vesselId, String vessel, String voyage,
            String carrierId, String portLoading, String portDischarge, String placeDelivery,
            List<String> containers, String description, @JsonAlias({"grossWeightKg"}) BigDecimal grossWeight,
            @JsonAlias({"measurementM3"}) BigDecimal measurement, String freightTerms, LocalDate issueDate,
            LocalDate shippedOnBoard, @JsonAlias({"exportId"}) String linkedExportId,
            @JsonAlias({"invoiceId"}) String linkedInvoiceId, @JsonAlias({"dueId"}) String linkedDueId,
            @JsonAlias({"embarqueId"}) String linkedEmbarqueId, String observations, Long version) {
    }

    public record StatusCommand(String status, String observacao) {
    }
}
