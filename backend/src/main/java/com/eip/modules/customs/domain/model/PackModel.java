package com.eip.modules.customs.domain.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/** Modelo de dominio da Packing List (docs/packing-list-contract.md). */
public final class PackModel {

    private PackModel() {
    }

    public record PackingList(UUID id, UUID organizationId, String number, PackStatus status, UUID invoiceId,
            String invoiceNumber, String exporterName, String exporterCnpj, UUID buyerId, String buyerName,
            String buyerCountry, String portOrigin, String portDestination, UUID embarqueId,
            String embarqueNumber, LocalDate issueDate, String observations, int totalPackages,
            BigDecimal totalGrossWeight, BigDecimal totalNetWeight, BigDecimal totalVolume,
            BigDecimal invoiceGrossWeight, BigDecimal invoiceNetWeight, BigDecimal weightDiscrepancyPercent,
            int completenessScore, UUID createdBy, String createdByName, OffsetDateTime createdAt,
            OffsetDateTime updatedAt, long version) {
    }

    /** Campos editaveis do cabecalho, ja resolvidos contra os cadastros. */
    public record Header(String number, UUID invoiceId, String exporterName, String exporterCnpj, UUID buyerId,
            String buyerName, String buyerCountry, String portOrigin, String portDestination,
            LocalDate issueDate, String observations) {
    }

    public record Item(UUID id, UUID productId, String productName, String description, String ncm,
            BigDecimal quantity, String unit, BigDecimal netWeightKg, BigDecimal grossWeightKg,
            String packageType, int packageCount, String dimensions, String marks, BigDecimal volumeM3) {
    }

    public record Totals(int packages, BigDecimal grossWeight, BigDecimal netWeight, BigDecimal volume) {
    }

    /** Pesos totais da invoice e dados de comparacao (soma dos itens da invoice). */
    public record InvoiceFacts(UUID id, String number, BigDecimal grossWeight, BigDecimal netWeight,
            List<InvoiceLine> lines) {
    }

    public record InvoiceLine(String ncm, BigDecimal quantity) {
    }

    public record InvoiceSeed(InvoiceFacts facts, Header header, List<Item> items) {
    }

    public record Filter(String status, String buyer, LocalDate from, LocalDate to, String q) {
        public static Filter none() {
            return new Filter(null, null, null, null, null);
        }
    }

    public record Check(String name, String status, String message, String severity, String suggestion) {
    }

    public record Evaluation(List<Check> checks, int score, boolean criticalFail) {
    }

    public record Metrics(long totalPackingLists, long pendentesValidacao, int scoreCompletudeMedia,
            long vinculadosEmbarques) {
    }

    public record Options(List<String> buyers) {
    }

    public record Document(UUID id, UUID packingListId, String kind, String documentType, String documentNumber,
            String status, String storageKey, String mimeType, Long sizeBytes, String fileName,
            String ocrSummaryJson, OffsetDateTime createdAt) {
    }

    public record Event(UUID id, String event, String details, String origin, String userName,
            OffsetDateTime createdAt) {
    }
}
