package com.eip.modules.customs.domain.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/** Modelo de dominio da Commercial Invoice (docs/invoice-contract.md). */
public final class InvModel {

    private InvModel() {
    }

    public record Invoice(UUID id, UUID organizationId, String invoiceNumber, InvStatus status, String exporterName,
            String exporterCnpj, UUID buyerId, String buyerName, String buyerAddress, String buyerCountry,
            String portOrigin, String portDestination, String incoterm, String paymentMethod, String saleCondition,
            String currency, BigDecimal exchangeRate, LocalDate exchangeRateDate, String exchangeRateSource,
            LocalDate issueDate, BigDecimal subtotal, BigDecimal freight, BigDecimal insurance, BigDecimal discount,
            BigDecimal otherExpenses, BigDecimal totalValue, BigDecimal totalNetWeight, BigDecimal totalGrossWeight,
            BigDecimal totalQuantity, String contractNumber, UUID exportId, UUID dueId, String packingListNumber,
            int completionPercentage, Integer docScore, Integer rejectionProbability, UUID createdBy,
            String createdByName, OffsetDateTime createdAt, OffsetDateTime updatedAt, long version,
            String exportReference, String dueNumber) {
    }

    /** Campos editaveis do cabecalho, ja resolvidos contra os cadastros. */
    public record Header(String invoiceNumber, String exporterName, String exporterCnpj, UUID buyerId,
            String buyerName, String buyerAddress, String buyerCountry, String portOrigin, String portDestination,
            String incoterm, String paymentMethod, String saleCondition, String currency, BigDecimal exchangeRate,
            LocalDate exchangeRateDate, String exchangeRateSource, LocalDate issueDate, BigDecimal freight,
            BigDecimal insurance, BigDecimal discount, BigDecimal otherExpenses, String contractNumber,
            UUID exportId, UUID dueId, String packingListNumber) {
    }

    public record Item(UUID id, UUID productId, String productName, String commercialDescription,
            String technicalDescription, String ncm, BigDecimal quantity, String unit, BigDecimal netWeightKg,
            BigDecimal grossWeightKg, BigDecimal unitPrice, BigDecimal totalValue, String countryOrigin,
            String lot) {
    }

    public record Totals(BigDecimal subtotal, BigDecimal totalValue, BigDecimal netWeight, BigDecimal grossWeight,
            BigDecimal quantity) {
    }

    public record Filter(String status, String buyer, String country, String currency, String port,
            LocalDate from, LocalDate to, String q) {
        public static Filter none() {
            return new Filter(null, null, null, null, null, null, null, null);
        }
    }

    public record Check(String name, String status, String message, String severity, String suggestion) {
    }

    public record Evaluation(List<Check> checks, int score, int rejectionProbability, int completion,
            boolean criticalFail) {
    }

    /** Fatos dos cadastros usados pelo validador. */
    public record ReferenceData(boolean buyerKnown, boolean countryKnown) {
    }

    public record Document(UUID id, UUID invoiceId, String kind, String documentType, String documentNumber,
            String status, String storageKey, String mimeType, Long sizeBytes, String fileName,
            String ocrSummaryJson, OffsetDateTime createdAt) {
    }

    public record Event(UUID id, String event, String details, String origin, String userName,
            OffsetDateTime createdAt) {
    }

    public record Metrics(long totalInvoices, long draftCount, long approvedCount, long sentCount,
            BigDecimal totalValueUsd, int avgDocScore) {
    }

    public record Options(List<String> buyers, List<String> countries, List<String> currencies,
            List<String> ports) {
    }

    /** Dados da exportacao para pre-preencher a invoice. */
    public record ExportSeed(UUID exportId, UUID dueId, Header header, List<Item> items) {
    }
}
