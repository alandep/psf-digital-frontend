package com.eip.modules.customs.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/** DTOs do RE (nomes alinhados a src/types/registro-exportacao.ts). */
public final class ReViews {

    private ReViews() {
    }

    public record ReView(UUID id, String reNumber, String status, String statusLabel, String exporterName,
            String exporterCnpj, String clientName, String destinationCountry, String productName, String incoterm,
            String portOrigin, String transportMode, String operationNature, String currency, BigDecimal totalValue,
            String originalSource, LocalDate originalDate, Integer migrationScore, Integer consistencyScore,
            UUID linkedDueId, String linkedDueNumber, UUID linkedExportId, String createdBy,
            OffsetDateTime createdAt, OffsetDateTime importedAt, OffsetDateTime updatedAt, long version) {
    }

    public record ReProductView(UUID id, UUID reId, String productName, String ncm, BigDecimal quantity,
            String unit, BigDecimal value, BigDecimal netWeightKg, BigDecimal grossWeightKg, String lot) {
    }

    public record ReDocumentView(UUID id, UUID reId, String documentType, String documentNumber, String status,
            LocalDate issueDate) {
    }

    public record ReDivergenceView(String id, UUID reId, String field, String reValue, String currentValue,
            String severity, String suggestion, int aiConfidence) {
    }

    public record ReTimelineView(String id, String event, OffsetDateTime date, String user, String details) {
    }

    public record ReMetricsView(long total, long importados, long convertidos, long pendentes, long divergentes,
            int scoreMigracaoMedio) {
    }

    public record StatusOption(String value, String label) {
    }

    public record ReOptionsView(List<String> exportadores, List<String> paises, List<String> produtos,
            List<StatusOption> status) {
    }

    public record ImportErrorView(int linha, String mensagem) {
    }

    public record ImportResultView(List<ReView> importados, List<ImportErrorView> erros) {
    }

    public record ConvertResultView(ReView re, String dueId, String dueNumber) {
    }

    public record ReSuggestionView(String field, String suggestion, String reason, String source, int confidence) {
    }

    public record ReInsightView(int migrationScore, int consistencyScore, String conversionReadiness,
            List<ReSuggestionView> suggestions, String executiveSummary, String model, OffsetDateTime generatedAt,
            boolean cached) {
    }

    /** Payload gravado em re_ai_insight. */
    public record ReInsightPayload(int migrationScore, int consistencyScore, String conversionReadiness,
            List<ReSuggestionView> suggestions, String executiveSummary) {
    }

    /** Corpo de POST / e PUT /{id} (REWriteRequest). {@code itens} nulo no PUT mantem os itens atuais. */
    public record ReCommand(String reNumber, String exporterName, String exporterCnpj, String clientName,
            String destinationCountry, String incoterm, String portOrigin, String transportMode,
            String operationNature, String currency, BigDecimal totalValue, LocalDate originalDate,
            List<ItemCommand> itens, Long version) {
    }

    public record ItemCommand(UUID id, String productName, String ncm, BigDecimal quantity, String unit,
            BigDecimal value, BigDecimal netWeightKg, BigDecimal grossWeightKg, String lot) {
    }
}
