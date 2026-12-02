package com.eip.modules.customs.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

/** DTOs da Commercial Invoice (nomes de src/types/invoice.ts). */
public final class InvViews {

    private InvViews() {
    }

    public record InvoiceView(String id, String invoiceNumber, String status, String statusLabel,
            String exporterName, String exporterCnpj, String buyerId, String buyerName, String buyerAddress,
            String buyerCountry, String portOrigin, String portDestination, String incoterm, String paymentMethod,
            String paymentMethodLabel, String saleCondition, String saleConditionLabel, String currency,
            BigDecimal exchangeRate, LocalDate exchangeRateDate, String exchangeRateSource, LocalDate issueDate,
            BigDecimal subtotal, BigDecimal freight, BigDecimal insurance, BigDecimal discount,
            BigDecimal otherExpenses, BigDecimal totalValue, BigDecimal totalWeight, BigDecimal totalGrossWeight,
            BigDecimal totalQuantity, String linkedContractNumber, String exportId, String linkedExportId,
            String dueId, String linkedDueNumber, String linkedPackingList, int completionPercentage,
            int aiDocScore, int rejectionProbability, OffsetDateTime createdAt, OffsetDateTime updatedAt,
            String createdBy, long version) {
        // Aliases com os nomes usados pelo frontend (src/types/invoice.ts).
        @com.fasterxml.jackson.annotation.JsonProperty("contractNumber")
        public String contractNumber() {
            return linkedContractNumber;
        }

        @com.fasterxml.jackson.annotation.JsonProperty("packingListNumber")
        public String packingListNumber() {
            return linkedPackingList;
        }

        @com.fasterxml.jackson.annotation.JsonProperty("docScore")
        public int docScore() {
            return aiDocScore;
        }

        @com.fasterxml.jackson.annotation.JsonProperty("totalNetWeight")
        public BigDecimal totalNetWeight() {
            return totalWeight;
        }

        @com.fasterxml.jackson.annotation.JsonProperty("linkedExportNumber")
        public String linkedExportNumber() {
            return linkedExportId;
        }

    }

    public record InvoiceProductView(String id, String invoiceId, String productId, String productName,
            String commercialDescription, String technicalDescription, String ncm, BigDecimal quantity,
            String unit, BigDecimal netWeightKg, BigDecimal grossWeightKg, BigDecimal unitPrice,
            BigDecimal totalValue, String countryOrigin, String lot) {
    }

    public record InvoiceRelatedDocView(String id, String invoiceId, String documentType, String documentNumber,
            String status, String kind, String fileName) {
    }

    public record InvoiceValidationView(String id, String invoiceId, String checkName, String status,
            String severity, String message, String suggestion) {
    }

    public record InvoiceTimelineView(String id, String invoiceId, String event, OffsetDateTime date, String user,
            String details) {
    }

    public record InvoiceMetricsView(long totalInvoices, long draftCount, long approvedCount, long sentCount,
            BigDecimal totalValueUSD, int avgDocScore) {
    }

    public record Option(String value, String label) {
    }

    public record InvoiceOptionsView(List<Option> statuses, List<Option> paymentMethods,
            List<Option> saleConditions, List<String> buyers, List<String> countries, List<String> currencies,
            List<String> ports) {
    }

    /** Comando de criacao/edicao do cabecalho; ids resolvem nomes/endereco no backend. */
    public record InvoiceCommand(String invoiceNumber, String exporterName, String exporterCnpj, String buyerId,
            String buyerName, String buyerAddress, String buyerCountry, String portOrigin, String portDestination,
            String incoterm, String paymentMethod, String saleCondition, String currency, BigDecimal exchangeRate,
            LocalDate exchangeRateDate, String exchangeRateSource, LocalDate issueDate, BigDecimal freight,
            BigDecimal insurance, BigDecimal discount, BigDecimal otherExpenses, String contractNumber,
            String exportId, String dueId, String packingListNumber, Long version) {
    }

    public record ItemCommand(String productId, String productName, String commercialDescription,
            String technicalDescription, String ncm, BigDecimal quantity, String unit, BigDecimal netWeightKg,
            BigDecimal grossWeightKg, BigDecimal unitPrice, String countryOrigin, String lot) {
    }

    public record StatusCommand(String status, String observacao) {
    }

    public record RelatedDocCommand(String documentType, String documentNumber, String status) {
    }
}
