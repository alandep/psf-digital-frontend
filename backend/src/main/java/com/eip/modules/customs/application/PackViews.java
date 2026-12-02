package com.eip.modules.customs.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonAlias;

/** DTOs da Packing List (nomes de src/types/packing-list.ts). */
public final class PackViews {

    private PackViews() {
    }

    public record PackingListView(String id, String packingListNumber, String linkedInvoice,
            String linkedInvoiceId, String exporter, String exporterCnpj, String buyerId, String buyer,
            String buyerCountry, String portOrigin, String portDestination, int totalPackages,
            BigDecimal totalGrossWeight, BigDecimal totalNetWeight, BigDecimal totalVolume, String status,
            String statusLabel, int completenessScore, String linkedEmbarqueId, String linkedEmbarqueNumber,
            BigDecimal invoiceGrossWeight, BigDecimal invoiceNetWeight, BigDecimal weightDiscrepancyPercent,
            LocalDate issueDate, OffsetDateTime createdAt, OffsetDateTime updatedAt, String createdBy,
            String observations, long version) {
    }

    public record PackingListItemView(String id, String packingListId, String productId, String productName,
            String description, String ncm, BigDecimal quantity, String unit, BigDecimal netWeight,
            BigDecimal grossWeight, String packageType, String packageTypeLabel, int packageCount,
            String dimensions, String marks) {
    }

    public record ValidationView(String id, String packingListId, String checkName, String status,
            String severity, String message, String suggestion) {
    }

    public record TimelineView(String id, String packingListId, String event, OffsetDateTime date, String user,
            String details) {
    }

    public record DocumentView(String id, String packingListId, String documentType, String documentNumber,
            String status, String kind, String fileName) {
    }

    public record MetricsView(long totalPackingLists, long pendentesValidacao, int scoreCompletudeMedia,
            long vinculadosEmbarques) {
    }

    public record Option(String value, String label) {
    }

    public record OptionsView(List<Option> statuses, List<Option> packageTypes, List<String> buyers) {
    }

    /** Comando de criacao/edicao do cabecalho; ids resolvem nomes no backend. */
    public record PackingListCommand(String packingListNumber,
            @JsonAlias({"invoiceId"}) String linkedInvoiceId,
            @JsonAlias({"exporterName"}) String exporter, String exporterCnpj, String buyerId,
            @JsonAlias({"buyerName"}) String buyer, String buyerCountry, String portOrigin,
            String portDestination, LocalDate issueDate, String observations, Long version) {
    }

    public record ItemCommand(String productId, String productName, String description, String ncm,
            BigDecimal quantity, String unit, @JsonAlias({"netWeightKg"}) BigDecimal netWeight,
            @JsonAlias({"grossWeightKg"}) BigDecimal grossWeight, String packageType, Integer packageCount,
            String dimensions, String marks) {
    }

    public record StatusCommand(String status, String embarqueId, String observacao) {
    }
}
