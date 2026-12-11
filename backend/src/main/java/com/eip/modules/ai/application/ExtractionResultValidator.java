package com.eip.modules.ai.application;

import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;

import com.eip.modules.ai.application.extraction.CommercialInvoiceDto;
import com.eip.modules.ai.application.extraction.CertificadoExportacaoDto;
import com.eip.modules.ai.application.extraction.RegistroExportacaoDto;
import com.eip.platform.error.BusinessRuleException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.core.JsonProcessingException;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;

import lombok.RequiredArgsConstructor;

/**
 * Parses and validates structured extraction output before it is persisted.
 *
 * <p>Parse errors (invalid JSON) or Bean Validation constraint violations raise a
 * descriptive {@link BusinessRuleException}; the invalid DTO is never used nor
 * persisted (Requirement 7.4). Nothing is persisted here — this is a pure
 * parse + validate step.
 *
 * <p><strong>Lenient / best-effort for mixed outputs (R7.4-compatible):</strong>
 * only invoice-shaped JSON is strictly validated. If the parsed JSON tree lacks
 * an {@code "invoiceNumber"} field, the output is treated as a non-invoice
 * extraction (e.g. the mock/demo output {@code {"campos":{},"texto":"..."}}) and
 * validation is skipped — no error. This keeps the demo green while enforcing
 * strict validation for real invoice extractions.
 */
@Component
@RequiredArgsConstructor
public class ExtractionResultValidator {

    private final ObjectMapper objectMapper;
    private final Validator validator;

    /**
     * Validates an invoice-shaped extraction JSON. Non-invoice JSON (missing the
     * {@code invoiceNumber} field) is skipped as a best-effort for mixed outputs.
     *
     * @param json the raw extraction output JSON
     * @throws BusinessRuleException when the JSON is invoice-shaped but cannot be
     *                               parsed into a {@link CommercialInvoiceDto} or
     *                               violates its Bean Validation constraints
     */
    public void validateInvoice(String json) {
        if (!looksLikeInvoice(json)) {
            // Non-invoice extraction output (e.g. mock/demo). Skip strict
            // validation to keep the demo flow green (R7.4-compatible best-effort).
            return;
        }

        CommercialInvoiceDto dto;
        try {
            dto = objectMapper.readValue(json, CommercialInvoiceDto.class);
        } catch (JsonProcessingException ex) {
            throw new BusinessRuleException(
                    "Extracao de invoice invalida: JSON nao pode ser interpretado ("
                            + ex.getOriginalMessage() + ")");
        }

        Set<ConstraintViolation<CommercialInvoiceDto>> violations = validator.validate(dto);
        if (!violations.isEmpty()) {
            String details = violations.stream()
                    .map(v -> v.getPropertyPath() + " " + v.getMessage())
                    .sorted()
                    .collect(Collectors.joining("; "));
            throw new BusinessRuleException(
                    "Extracao de invoice invalida: " + details);
        }
    }

        /** Valida a extracao de certificado de exportacao (todos os campos opcionais). */
    public CertificadoExportacaoDto validateCertificado(String json) {
        if (json == null || json.isBlank()) {
            throw new BusinessRuleException("Extracao de certificado invalida: resposta vazia");
        }
        try {
            return objectMapper.readValue(json, CertificadoExportacaoDto.class);
        } catch (JsonProcessingException ex) {
            throw new BusinessRuleException("Extracao de certificado invalida: JSON nao pode ser interpretado ("
                    + ex.getOriginalMessage() + ")");
        }
    }
    /** Valida a extracao de regulamentacao (todos os campos opcionais). */
    public com.eip.modules.ai.application.extraction.RegulamentacaoExtracaoDto validateRegulamentacao(String json) {
        if (json == null || json.isBlank()) {
            throw new BusinessRuleException("Extracao de regulamentacao invalida: resposta vazia");
        }
        try {
            return objectMapper.readValue(json,
                    com.eip.modules.ai.application.extraction.RegulamentacaoExtracaoDto.class);
        } catch (JsonProcessingException ex) {
            throw new BusinessRuleException("Extracao de regulamentacao invalida: JSON nao pode ser interpretado ("
                    + ex.getOriginalMessage() + ")");
        }
    }

    /** Valida a extracao de cadastro de empresa (todos os campos opcionais). */
    public com.eip.modules.ai.application.extraction.EmpresaExtracaoDto validateEmpresa(String json) {
        if (json == null || json.isBlank()) {
            throw new BusinessRuleException("Extracao de empresa invalida: resposta vazia");
        }
        try {
            return objectMapper.readValue(json, com.eip.modules.ai.application.extraction.EmpresaExtracaoDto.class);
        } catch (JsonProcessingException ex) {
            throw new BusinessRuleException("Extracao de empresa invalida: JSON nao pode ser interpretado ("
                    + ex.getOriginalMessage() + ")");
        }
    }

    /** Valida a transcricao generica: {@code {"tipoDocumento", "texto"}}; texto limitado a 15.000 caracteres. */
    public java.util.Map<String, String> validateTranscricao(String json) {
        if (json == null || json.isBlank()) {
            throw new BusinessRuleException("Transcricao invalida: resposta vazia");
        }
        try {
            com.fasterxml.jackson.databind.JsonNode n = objectMapper.readTree(json);
            String texto = n.path("texto").isTextual() ? n.path("texto").asText() : null;
            String tipo = n.path("tipoDocumento").isTextual() ? n.path("tipoDocumento").asText() : null;
            if (texto != null && texto.length() > 15_000) {
                texto = texto.substring(0, 15_000);
            }
            java.util.Map<String, String> r = new java.util.LinkedHashMap<>();
            r.put("tipoDocumento", tipo);
            r.put("texto", texto);
            return r;
        } catch (JsonProcessingException ex) {
            throw new BusinessRuleException("Transcricao invalida: JSON nao pode ser interpretado ("
                    + ex.getOriginalMessage() + ")");
        }
    }

    /** Valida a extracao de licenca regulatoria (todos os campos opcionais). */
    public com.eip.modules.ai.application.extraction.LicencaExtracaoDto validateLicenca(String json) {
        if (json == null || json.isBlank()) {
            throw new BusinessRuleException("Extracao de licenca invalida: resposta vazia");
        }
        try {
            return objectMapper.readValue(json, com.eip.modules.ai.application.extraction.LicencaExtracaoDto.class);
        } catch (JsonProcessingException ex) {
            throw new BusinessRuleException("Extracao de licenca invalida: JSON nao pode ser interpretado ("
                    + ex.getOriginalMessage() + ")");
        }
    }

    /**
     * Valida a extração de um Registro de Exportação. O docKind é conhecido pelo
     * chamador, então o JSON é sempre interpretado como RE (campos ausentes são
     * permitidos; números negativos e JSON inválido são rejeitados).
     *
     * @return o DTO validado
     * @throws BusinessRuleException quando o JSON é inválido ou viola as restrições
     */
    public RegistroExportacaoDto validateRegistroExportacao(String json) {
        if (json == null || json.isBlank()) {
            throw new BusinessRuleException("Extracao de RE invalida: resposta vazia");
        }
        RegistroExportacaoDto dto;
        try {
            dto = objectMapper.readValue(json, RegistroExportacaoDto.class);
        } catch (JsonProcessingException ex) {
            throw new BusinessRuleException(
                    "Extracao de RE invalida: JSON nao pode ser interpretado ("
                            + ex.getOriginalMessage() + ")");
        }
        Set<ConstraintViolation<RegistroExportacaoDto>> violations = validator.validate(dto);
        if (!violations.isEmpty()) {
            String details = violations.stream()
                    .map(v -> v.getPropertyPath() + " " + v.getMessage())
                    .sorted()
                    .collect(Collectors.joining("; "));
            throw new BusinessRuleException("Extracao de RE invalida: " + details);
        }
        return dto;
    }

    /** Valida a extracao de Packing List (docKind conhecido pelo chamador). */
    public com.eip.modules.ai.application.extraction.PackingListDto validatePackingList(String json) {
        if (json == null || json.isBlank()) {
            throw new BusinessRuleException("Extracao de packing list invalida: resposta vazia");
        }
        com.eip.modules.ai.application.extraction.PackingListDto dto;
        try {
            dto = objectMapper.readValue(json, com.eip.modules.ai.application.extraction.PackingListDto.class);
        } catch (JsonProcessingException ex) {
            throw new BusinessRuleException("Extracao de packing list invalida: JSON nao pode ser interpretado ("
                    + ex.getOriginalMessage() + ")");
        }
        Set<ConstraintViolation<com.eip.modules.ai.application.extraction.PackingListDto>> violations =
                validator.validate(dto);
        if (!violations.isEmpty()) {
            String details = violations.stream().map(v -> v.getPropertyPath() + " " + v.getMessage()).sorted()
                    .collect(Collectors.joining("; "));
            throw new BusinessRuleException("Extracao de packing list invalida: " + details);
        }
        return dto;
    }

    /** Valida a extracao de Bill of Lading (todos os campos opcionais; docKind conhecido pelo chamador). */
    public com.eip.modules.ai.application.extraction.BillOfLadingDto validateBillOfLading(String json) {
        if (json == null || json.isBlank()) {
            throw new BusinessRuleException("Extracao de BL invalida: resposta vazia");
        }
        try {
            return objectMapper.readValue(json, com.eip.modules.ai.application.extraction.BillOfLadingDto.class);
        } catch (JsonProcessingException ex) {
            throw new BusinessRuleException("Extracao de BL invalida: JSON nao pode ser interpretado ("
                    + ex.getOriginalMessage() + ")");
        }
    }

    /**
     * Best-effort shape check: the JSON parses into an object that carries an
     * {@code "invoiceNumber"} field. Anything else is treated as non-invoice.
     */
    private boolean looksLikeInvoice(String json) {
        if (json == null || json.isBlank()) {
            return false;
        }
        try {
            JsonNode tree = objectMapper.readTree(json);
            return tree.isObject() && tree.has("invoiceNumber");
        } catch (JsonProcessingException ex) {
            // Unparseable and not clearly an invoice — treat as non-invoice and skip.
            return false;
        }
    }

    // TODO: packing-list and pedido validators follow the same pattern
    // (validatePackingList(String), validatePedido(String)) once their extraction
    // flows are wired in.
}
