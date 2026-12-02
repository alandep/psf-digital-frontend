package com.eip.modules.customs.domain.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Tipos de dominio do RE legado. */
public final class ReModel {

    private ReModel() {
    }

    public record Header(String reNumber, String exporterName, String exporterCnpj, String clientName,
            String destinationCountry, String incoterm, String portOrigin, String transportMode,
            String operationNature, String currency, BigDecimal totalValue, LocalDate originalDate) {
    }

    public record Re(UUID id, UUID organizationId, String reNumber, ReStatus status, String exporterName,
            String exporterCnpj, String clientName, String destinationCountry, String productName,
            String incoterm, String portOrigin, String transportMode, String operationNature, String currency,
            BigDecimal totalValue, String originalSource, LocalDate originalDate, Integer migrationScore,
            Integer consistencyScore, UUID linkedDueId, String linkedDueNumber, UUID linkedExportId,
            String createdBy, OffsetDateTime createdAt, OffsetDateTime importedAt, OffsetDateTime updatedAt,
            long version) {
    }

    public record Item(UUID id, String productName, String ncm, BigDecimal quantity, String unit, BigDecimal value,
            BigDecimal netWeightKg, BigDecimal grossWeightKg, String lot) {
    }

    public record Document(UUID id, String docType, String docNumber, String status, LocalDate issueDate) {
    }

    public record Event(UUID id, String event, String details, String userName, OffsetDateTime createdAt) {
    }

    public record Filter(String status, String exporter, String country, String product, LocalDate from,
            LocalDate to, String linkDue, String q) {
    }

    public record Metrics(long total, long imported, long converted, long pending, long divergent,
            int avgMigrationScore) {
    }

    public record Options(List<String> exporters, List<String> countries, List<String> products) {
    }

    /**
     * Resultado das consultas aos cadastros atuais do EIP feitas pelo adaptador.
     * {@code orgCnpjs}: CNPJs (so digitos) das entidades legais da organizacao, com a razao social.
     * {@code ncmCatalogAvailable}: a organizacao tem registros em ncm_classification.
     * {@code knownNcms}: NCMs (so digitos) dos itens que existem no catalogo.
     */
    public record ReferenceData(List<LegalEntityRef> legalEntities, boolean clientFound, boolean countryFound,
            boolean portFound, boolean ncmCatalogAvailable, Set<String> knownNcms) {
    }

    public record LegalEntityRef(String cnpjDigits, String razaoSocial) {
    }

    public record Divergence(String field, String reValue, String currentValue, String severity,
            String suggestion, int aiConfidence) {
    }

    /** Insight de IA gravado em re_ai_insight. */
    public record Insight(String payloadJson, String inputHash, String model, OffsetDateTime generatedAt) {
    }

    public record Evaluation(List<Divergence> divergences, int migrationScore, int consistencyScore,
            ReStatus status) {
    }
}
