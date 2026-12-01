package com.eip.modules.customs.domain.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/** Registros imutaveis do dominio da DU-E. */
public final class DueModel {

    private DueModel() {
    }

    /** Cabecalho da DU-E. */
    public record Due(UUID id, UUID organizationId, UUID exportId, String reference, String numeroOficial,
            DueStatus status, String exporterName, String exporterCnpj, String importerName,
            String destinationCountry, String portOrigin, String portDestination, String incoterm,
            String transportMode, String contractNumber, String invoiceNumber, String currency,
            BigDecimal totalValue, int complianceScore, int rejectionProbability, int completionPercentage,
            OffsetDateTime lastSiscomexSync, UUID createdBy, String createdByName, OffsetDateTime createdAt,
            OffsetDateTime updatedAt, long version) {

        public Due withStatus(DueStatus s, String oficial) {
            return new Due(id, organizationId, exportId, reference, oficial, s, exporterName, exporterCnpj,
                    importerName, destinationCountry, portOrigin, portDestination, incoterm, transportMode,
                    contractNumber, invoiceNumber, currency, totalValue, complianceScore, rejectionProbability,
                    completionPercentage, lastSiscomexSync, createdBy, createdByName, createdAt, updatedAt, version);
        }
    }

    /** Dados editaveis do cabecalho (PUT / POST). */
    public record Header(String exporterName, String exporterCnpj, String importerName, String destinationCountry,
            String portOrigin, String portDestination, String incoterm, String transportMode,
            String contractNumber, String invoiceNumber, String currency, BigDecimal totalValue) {
    }

    public record Item(UUID id, String productName, String ncm, BigDecimal quantity, String unit,
            BigDecimal unitPrice, BigDecimal totalValue, BigDecimal netWeightKg, BigDecimal grossWeightKg,
            List<String> lots) {
    }

    public record Attribute(UUID id, String ncm, String name, String value, boolean required, boolean aiSuggested,
            int aiConfidence, String source) {
    }

    public record Document(UUID id, UUID documentId, String docType, String docNumber, LocalDate issueDate,
            String status, Integer ocrScore, OffsetDateTime linkedAt) {
    }

    /** Documento com o JSON bruto de {@code ocr_summary} (storageKey, nome, resultado do OCR). */
    public record DocumentRecord(Document document, String summaryJson) {
    }

    /** Ultimo insight de IA salvo ({@code payload} em JSON). */
    public record Insight(String payloadJson, String inputHash, String model, OffsetDateTime generatedAt) {
    }

    public record Event(UUID id, UUID dueId, UUID organizationId, String kind, String status, String action,
            String details, String integration, UUID userId, String userName, String ip, OffsetDateTime createdAt) {
    }

    public record Validation(String id, String checkName, String status, String severity, String message,
            String suggestion) {
    }

    /** Resultado das validacoes deterministicas (secao 4). */
    public record Evaluation(List<Validation> validations, int score, int rejectionProbability,
            int completionPercentage) {
    }

    /** Linha de listagem: cabecalho + resumo dos itens. */
    public record Summary(Due due, String productName, String ncm, BigDecimal quantity, String unit) {
    }

    public record Filter(String status, String exporter, String country, String product, String port,
            LocalDate from, LocalDate to, String q) {
    }

    public record Metrics(long total, long drafts, long sent, long approved, long rejected, int avgScore) {
    }

    public record Options(List<String> exporters, List<String> countries, List<String> products,
            List<String> ports) {
    }

    /** Dados da exportacao usados para pre-preencher a DU-E. */
    public record ExportSeed(UUID exportId, Header header, List<Item> items) {
    }
}
