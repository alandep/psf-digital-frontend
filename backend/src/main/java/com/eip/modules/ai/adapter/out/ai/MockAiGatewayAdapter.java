package com.eip.modules.ai.adapter.out.ai;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import com.eip.modules.ai.domain.model.AiExecutionPolicy;
import com.eip.modules.ai.domain.model.AiModel;
import com.eip.modules.ai.domain.model.AiPromptSpec;
import com.eip.modules.ai.domain.model.AiRequest;
import com.eip.modules.ai.domain.model.AiResult;

/**
 * DEV / mock provider gateway. Returns deterministic results so the front's
 * aiOperations mock and the document-analysis flow work without a real API.
 *
 * <p>Metering signals ({@code inputUnits}/{@code outputUnits}) are derived from
 * the input length; {@code ocrPages} is 0. The provider/model come from the
 * {@link AiModel} the router resolved — they are configuration, never hardcoded
 * in the domain.
 *
 * <p>TODO: replace with a Vertex AI adapter active in the cloud profile. The
 * router picks provider/model and this adapter calls the real API. This bean is
 * active in every profile except {@code cloud}; the real
 * Vertex adapter will be annotated {@code @Profile("cloud")} to replace it.
 */
@Component
@Profile("!cloud")
public class MockAiGatewayAdapter implements com.eip.modules.ai.domain.port.out.AiGatewayPort {

    /**
     * Deterministic invoice extraction JSON compatible with the OCR/extraction
     * (INVOICE) schema. Shared by {@code OCR_DOCUMENT}, {@code DOCUMENT_EXTRACTION}
     * and {@link #runMultimodal} so the structured output parser accepts the mock.
     */
    private static final String MOCK_INVOICE_JSON =
            "{\"invoiceNumber\":\"INV-2024-0001\",\"totalAmount\":4500,\"currency\":\"USD\","
                    + "\"incoterm\":\"FOB\",\"lines\":[{\"sku\":\"CAFE-AR\",\"quantity\":1000,\"unitPrice\":4.5}]}";

    /** Resposta mock para docKind REGULAMENTACAO. */
    private static final String MOCK_REGULAMENTACAO_JSON = "{\"officialNumber\":\"Portaria 123/2026\","
            + "\"title\":\"Requisitos sanitarios para exportacao de graos\",\"description\":null,"
            + "\"country\":\"CN\",\"regulatoryBody\":\"MAPA\",\"category\":\"SANITARIA\","
            + "\"regulationType\":\"PORTARIA\",\"publicationDate\":\"2026-01-05\","
            + "\"effectiveStartDate\":\"2026-02-01\",\"effectiveEndDate\":null,\"officialUrl\":null}";

    /** Resposta mock para docKind CADASTRO_EMPRESA. */
    private static final String MOCK_EMPRESA_JSON = "{\"razaoSocial\":\"Global Imports Inc\",\"nomeFantasia\":\"Global Imports\","
            + "\"taxId\":\"12-3456789\",\"pais\":\"US\",\"cidade\":\"Miami\",\"endereco\":\"100 Biscayne Blvd\","
            + "\"contatoNome\":\"John Smith\",\"email\":\"john@globalimports.com\",\"telefone\":\"+1 305 555 0100\","
            + "\"website\":null}";

    /** Resposta canônica para docKind CERTIFICADO_EXPORTACAO. */
    private static final String MOCK_CERT_JSON = "{\"certificateNumber\":\"FITO-2026-000123\",\"certificateType\":\"FITOSSANITARIO\","
            + "\"issuingAuthority\":\"MAPA\",\"issueDate\":\"2026-11-20\",\"expiryDate\":\"2027-05-20\","
            + "\"productName\":\"Soja em graos\",\"ncm\":\"12019000\",\"destinationCountry\":\"CN\","
            + "\"exporterName\":\"Exportadora Demo Ltda\",\"importerName\":\"Demo Trading Co\",\"lotNumber\":null}";
    /** Resposta canônica para docKind REGISTRO_EXPORTACAO (RE legado). */
    private static final String MOCK_RE_JSON =
            "{\"reNumber\":\"25/0012345-001\",\"originalDate\":\"2025-03-14\","
                    + "\"exporterName\":\"Exportadora Demo Ltda\",\"exporterCnpj\":\"11222333000181\","
                    + "\"clientName\":\"Demo Trading Co\",\"destinationCountry\":\"CN\","
                    + "\"incoterm\":\"FOB\",\"portOrigin\":\"BRSSZ\",\"transportMode\":\"MARITIMO\","
                    + "\"operationNature\":\"Venda\",\"currency\":\"USD\",\"totalValue\":4500,"
                    + "\"lines\":[{\"productName\":\"Cafe verde em graos\",\"ncm\":\"09011110\","
                    + "\"quantity\":1000,\"unit\":\"KG\",\"value\":4500,\"netWeightKg\":1000,"
                    + "\"grossWeightKg\":1020,\"lot\":\"L-001\"}]}";

    /** Resposta canônica para docKind BILL_OF_LADING (2 containers ISO 6346 válidos). */
    private static final String MOCK_BL_JSON = "{\"blNumber\":\"MSCU1234567\",\"type\":\"OBL\","
            + "\"shipper\":\"Exportadora Brasil Ltda\",\"consignee\":\"Global Imports Inc\","
            + "\"notifyParty\":\"Global Imports Inc\",\"vessel\":\"MSC Aurora\",\"voyage\":\"123E\","
            + "\"portLoading\":\"Santos\",\"portDischarge\":\"Hamburgo\",\"placeDelivery\":\"Hamburgo\","
            + "\"containers\":[\"CSQU3054383\",\"MSKU9070323\"],\"description\":\"Cafe verde em graos\","
            + "\"grossWeightKg\":40800,\"measurementM3\":66,\"freightTerms\":\"PREPAID\","
            + "\"issueDate\":\"2026-11-20\",\"shippedOnBoard\":\"2026-11-19\",\"observations\":null}";

    /** Resposta canônica para docKind LICENCA_REGULATORIA. */
    private static final String MOCK_LICENCA_JSON = "{\"officialNumber\":\"LPCO-2026-000123\","
            + "\"regulatoryBody\":\"MAPA\",\"productName\":\"Soja em graos\",\"destinationCountry\":\"CN\","
            + "\"issueDate\":\"2026-01-10\",\"expiryDate\":\"2027-01-10\"}";

    /** Resposta canônica para docKind PACKING_LIST. */
    private static final String MOCK_PACK_JSON = "{\"reference\":\"PL-2026-0001\",\"totalGrossWeightKg\":1020,"
            + "\"totalNetWeightKg\":1000,\"lines\":[{\"sku\":\"CAFE-AR\",\"quantity\":1000,"
            + "\"grossWeightKg\":1020,\"netWeightKg\":1000}]}";

    @Override
    public AiResult run(AiModel model, AiRequest request, AiExecutionPolicy policy, AiPromptSpec prompt) {
        String input = request.input() != null ? request.input() : "";
        long promptTokens = Math.max(1, input.length());
        String output = switch (request.task()) {
            case NCM_CLASSIFICATION -> "{\"ncm\":\"0901.11.10\",\"confidence\":0.93,"
                    + "\"rationale\":\"Café não torrado (mock).\","
                    + "\"alternatives\":[{\"ncm\":\"0901.21.00\",\"confidence\":0.4,\"reason\":\"Se torrado\"}]}";
            case DOCUMENT_SUMMARY -> "Resumo: " + truncate(input, 120);
            case TRANSLATION -> "Traducao (mock): " + truncate(input, 200);
            case RISK_ANALYSIS -> "Analise de risco (mock): risco moderado.";
            case DOCUMENT_EXTRACTION -> MOCK_INVOICE_JSON;
            case CHAT -> "Resposta (mock): " + truncate(input, 200);
            case TRANSPORT_SIMULATION -> "{\"carrier\":\"Transportadora Mock\",\"modal\":\"Rodoviário\","
                    + "\"route\":\"Origem → Destino\",\"rationale\":\"Melhor custo/prazo (mock).\","
                    + "\"estimatedTransitDays\":4,\"estimatedCost\":12500}";
            case EXPORT_NL_CREATION -> "{\"incoterm\":\"FOB\",\"origin\":\"Rondonópolis - MT\","
                    + "\"destination\":\"Hamburgo - Alemanha\",\"product\":\"Café verde\","
                    + "\"ncm\":\"0901.11.10\",\"quantity\":1000,\"unit\":\"KG\",\"notes\":\"Rascunho (mock).\"}";
            case OCR_DOCUMENT -> MOCK_INVOICE_JSON;
        };
        long outputTokens = Math.max(1, output.length());
        return AiResult.of(output, model.provider(), model.model(), 0,
                promptTokens, outputTokens, 0, promptTokens + outputTokens, "STOP", 0);
    }

    @Override
    public AiResult runMultimodal(AiModel model, AiRequest request, AiExecutionPolicy policy,
                                  AiPromptSpec prompt, StorageRef storageRef) {
        String input = request.input() != null ? request.input() : "";
        long promptTokens = Math.max(1, input.length());
        String output = input.contains("docKind=BILL_OF_LADING") ? MOCK_BL_JSON
                : input.contains("docKind=CADASTRO_EMPRESA") ? MOCK_EMPRESA_JSON
                : input.contains("docKind=REGULAMENTACAO") ? MOCK_REGULAMENTACAO_JSON
                : input.contains("docKind=LICENCA_REGULATORIA") ? MOCK_LICENCA_JSON
                : input.contains("docKind=CERTIFICADO_EXPORTACAO") ? MOCK_CERT_JSON
                : input.contains("docKind=REGISTRO_EXPORTACAO") ? MOCK_RE_JSON
                : input.contains("docKind=PACKING_LIST") ? MOCK_PACK_JSON : MOCK_INVOICE_JSON;
        long outputTokens = Math.max(1, output.length());
        return AiResult.of(output, model.provider(), model.model(), 2 /* ocrPages */,
                promptTokens, outputTokens, 0, promptTokens + outputTokens, "STOP", 0);
    }

    private static String truncate(String value, int max) {
        if (value.length() <= max) {
            return value;
        }
        return value.substring(0, max);
    }
}
