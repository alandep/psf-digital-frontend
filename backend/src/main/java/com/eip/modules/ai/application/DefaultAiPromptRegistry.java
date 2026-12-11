package com.eip.modules.ai.application;

import com.eip.modules.ai.domain.model.AiPromptSpec;
import com.eip.modules.ai.domain.model.AiTask;
import com.eip.modules.ai.domain.port.out.AiPromptRegistry;
import org.springframework.stereotype.Component;

/**
 * Default, deterministic {@link AiPromptRegistry}.
 *
 * <p>All business prompts live here, in the application layer — NOT in the Vertex
 * gateway adapter. That keeps the provider adapter business-agnostic: it never
 * needs to know what an NCM, invoice or packing list is; it only receives a
 * fully built {@link AiPromptSpec} (Requirements 6.1, 6.2, 6.3, 6.4).
 *
 * <p>This component is pure and deterministic: no external calls, just a switch
 * over {@link AiTask}. It is profile-agnostic (no {@code @Profile}) and inert
 * until {@code AiHubService} wires it in (task 5.8).
 */
@Component
public class DefaultAiPromptRegistry implements AiPromptRegistry {

    /**
     * OpenAPI-style JSON schema for {@code DOCUMENT_EXTRACTION}, mirroring the
     * {@link com.eip.modules.ai.application.extraction.CommercialInvoiceDto} shape
     * (invoiceNumber, totalAmount, currency, incoterm and the lines[] of
     * {sku, quantity, unitPrice}). Passed through to the provider as
     * {@code responseSchema} so Gemini returns structured JSON that the extraction
     * validator can parse and validate (task 9.2, Requirement 7.1).
     */
    private static final String INVOICE_RESPONSE_SCHEMA = """
            {
              "type": "object",
              "properties": {
                "invoiceNumber": { "type": "string" },
                "totalAmount": { "type": "number" },
                "currency": { "type": "string" },
                "incoterm": { "type": "string" },
                "lines": {
                  "type": "array",
                  "items": {
                    "type": "object",
                    "properties": {
                      "sku": { "type": "string" },
                      "quantity": { "type": "number" },
                      "unitPrice": { "type": "number" }
                    },
                    "required": ["sku", "quantity", "unitPrice"]
                  }
                }
              },
              "required": ["invoiceNumber", "totalAmount", "currency", "incoterm", "lines"]
            }""";

    /**
     * OpenAPI-style JSON schema for {@code NCM_CLASSIFICATION}. Forces Vertex to
     * return structured JSON (ncm, confidence, rationale and the alternatives[]
     * of {ncm, confidence, reason}) instead of a bare NCM code string. Passed
     * through to the provider as {@code responseSchema} so {@code StructuredOutputParser}
     * can parse/validate it into an {@code NcmClassification} (task 3.1, Requirements 14.2, 14.3).
     */
    private static final String NCM_RESPONSE_SCHEMA = """
            {
              "type": "object",
              "properties": {
                "ncm": { "type": "string" },
                "confidence": { "type": "number" },
                "rationale": { "type": "string" },
                "alternatives": {
                  "type": "array",
                  "items": {
                    "type": "object",
                    "properties": {
                      "ncm": { "type": "string" },
                      "confidence": { "type": "number" },
                      "reason": { "type": "string" }
                    },
                    "required": ["ncm", "confidence", "reason"]
                  }
                }
              },
              "required": ["ncm", "confidence", "rationale", "alternatives"]
            }""";

    /**
     * OpenAPI-style JSON schema for {@code TRANSPORT_SIMULATION}. Forces Vertex
     * to return structured JSON (carrier, modal, route, rationale and the
     * optional estimatedTransitDays/estimatedCost) instead of free text. Passed
     * through to the provider as {@code responseSchema} so {@code StructuredOutputParser}
     * can parse/validate it into a {@code TransportSimulation} (task 5.2, Requirements 15.2, 15.3).
     */
    private static final String TRANSPORT_RESPONSE_SCHEMA = """
            {
              "type": "object",
              "properties": {
                "carrier": { "type": "string" },
                "modal": { "type": "string" },
                "route": { "type": "string" },
                "rationale": { "type": "string" },
                "estimatedTransitDays": { "type": "integer" },
                "estimatedCost": { "type": "number" }
              },
              "required": ["carrier", "modal", "route", "rationale"]
            }""";

    /**
     * OpenAPI-style JSON schema for {@code EXPORT_NL_CREATION}. Forces Vertex to
     * return a structured export draft (incoterm, origin, destination, product,
     * optional ncm, quantity, unit and notes) from a natural-language command.
     * Passed through to the provider as {@code responseSchema} so
     * {@code StructuredOutputParser} can parse/validate it into an
     * {@code ExportDraft} for human review (task 7.2, Requirements 16.2, 16.3).
     */
    private static final String EXPORT_NL_RESPONSE_SCHEMA = """
            {
              "type": "object",
              "properties": {
                "incoterm": { "type": "string" },
                "origin": { "type": "string" },
                "destination": { "type": "string" },
                "product": { "type": "string" },
                "ncm": { "type": "string" },
                "quantity": { "type": "number" },
                "unit": { "type": "string" },
                "notes": { "type": "string" }
              },
              "required": ["incoterm", "origin", "destination", "product", "quantity", "unit"]
            }""";

    /** docKind do OCR de certificado de exportacao. */
    public static final String DOC_KIND_CERT = "CERTIFICADO_EXPORTACAO";

    private static final String CERT_RESPONSE_SCHEMA = """
            {
              "type": "object",
              "properties": {
                "certificateNumber": { "type": "string", "nullable": true },
                "certificateType": { "type": "string", "nullable": true },
                "issuingAuthority": { "type": "string", "nullable": true },
                "issueDate": { "type": "string", "nullable": true },
                "expiryDate": { "type": "string", "nullable": true },
                "productName": { "type": "string", "nullable": true },
                "ncm": { "type": "string", "nullable": true },
                "destinationCountry": { "type": "string", "nullable": true },
                "exporterName": { "type": "string", "nullable": true },
                "importerName": { "type": "string", "nullable": true },
                "lotNumber": { "type": "string", "nullable": true }
              }
            }""";
    /** docKind do OCR de Registro de Exportação (RE legado). */
    public static final String DOC_KIND_RE = "REGISTRO_EXPORTACAO";

    /** Schema do {@code RegistroExportacaoDto}: todos os campos anuláveis, nada obrigatório. */
    private static final String RE_RESPONSE_SCHEMA = """
            {
              "type": "object",
              "properties": {
                "reNumber": { "type": "string", "nullable": true },
                "originalDate": { "type": "string", "nullable": true },
                "exporterName": { "type": "string", "nullable": true },
                "exporterCnpj": { "type": "string", "nullable": true },
                "clientName": { "type": "string", "nullable": true },
                "destinationCountry": { "type": "string", "nullable": true },
                "incoterm": { "type": "string", "nullable": true },
                "portOrigin": { "type": "string", "nullable": true },
                "transportMode": { "type": "string", "nullable": true },
                "operationNature": { "type": "string", "nullable": true },
                "currency": { "type": "string", "nullable": true },
                "totalValue": { "type": "number", "nullable": true },
                "lines": {
                  "type": "array",
                  "items": {
                    "type": "object",
                    "properties": {
                      "productName": { "type": "string", "nullable": true },
                      "ncm": { "type": "string", "nullable": true },
                      "quantity": { "type": "number", "nullable": true },
                      "unit": { "type": "string", "nullable": true },
                      "value": { "type": "number", "nullable": true },
                      "netWeightKg": { "type": "number", "nullable": true },
                      "grossWeightKg": { "type": "number", "nullable": true },
                      "lot": { "type": "string", "nullable": true }
                    }
                  }
                }
              }
            }""";

    /** docKind do OCR de Packing List. */
    public static final String DOC_KIND_PACK = "PACKING_LIST";

    /** Schema do {@code PackingListDto}. */
    private static final String PACK_RESPONSE_SCHEMA = """
            {
              "type": "object",
              "properties": {
                "reference": { "type": "string" },
                "totalGrossWeightKg": { "type": "number" },
                "totalNetWeightKg": { "type": "number" },
                "lines": {
                  "type": "array",
                  "items": {
                    "type": "object",
                    "properties": {
                      "sku": { "type": "string" },
                      "quantity": { "type": "number" },
                      "grossWeightKg": { "type": "number" },
                      "netWeightKg": { "type": "number" }
                    },
                    "required": ["sku", "quantity", "grossWeightKg", "netWeightKg"]
                  }
                }
              },
              "required": ["reference", "totalGrossWeightKg", "totalNetWeightKg", "lines"]
            }""";

    /** docKind do OCR de Bill of Lading. */
    public static final String DOC_KIND_BL = "BILL_OF_LADING";

    /** Schema do {@code BillOfLadingDto}: todos os campos anulaveis. */
    private static final String BL_RESPONSE_SCHEMA = """
            {
              "type": "object",
              "properties": {
                "blNumber": { "type": "string", "nullable": true },
                "type": { "type": "string", "nullable": true },
                "shipper": { "type": "string", "nullable": true },
                "consignee": { "type": "string", "nullable": true },
                "notifyParty": { "type": "string", "nullable": true },
                "vessel": { "type": "string", "nullable": true },
                "voyage": { "type": "string", "nullable": true },
                "portLoading": { "type": "string", "nullable": true },
                "portDischarge": { "type": "string", "nullable": true },
                "placeDelivery": { "type": "string", "nullable": true },
                "containers": { "type": "array", "nullable": true, "items": { "type": "string" } },
                "description": { "type": "string", "nullable": true },
                "grossWeightKg": { "type": "number", "nullable": true },
                "measurementM3": { "type": "number", "nullable": true },
                "freightTerms": { "type": "string", "nullable": true },
                "issueDate": { "type": "string", "nullable": true },
                "shippedOnBoard": { "type": "string", "nullable": true },
                "observations": { "type": "string", "nullable": true }
              }
            }""";

    /** docKind do OCR de licenca regulatoria (modulo compliance). */
    public static final String DOC_KIND_LICENCA = "LICENCA_REGULATORIA";

    /** Schema do {@code LicencaExtracaoDto}: todos os campos anulaveis. */
    private static final String LICENCA_RESPONSE_SCHEMA = """
            {
              "type": "object",
              "properties": {
                "officialNumber": { "type": "string", "nullable": true },
                "regulatoryBody": { "type": "string", "nullable": true },
                "productName": { "type": "string", "nullable": true },
                "destinationCountry": { "type": "string", "nullable": true },
                "issueDate": { "type": "string", "nullable": true },
                "expiryDate": { "type": "string", "nullable": true }
              }
            }""";

    /** docKind do OCR de regulamentacao (modulo compliance). */
    public static final String DOC_KIND_REGULAMENTACAO = "REGULAMENTACAO";

    private static final String REGULAMENTACAO_RESPONSE_SCHEMA = """
            {
              "type": "object",
              "properties": {
                "officialNumber": { "type": "string", "nullable": true },
                "title": { "type": "string", "nullable": true },
                "description": { "type": "string", "nullable": true },
                "country": { "type": "string", "nullable": true },
                "regulatoryBody": { "type": "string", "nullable": true },
                "category": { "type": "string", "nullable": true },
                "regulationType": { "type": "string", "nullable": true },
                "publicationDate": { "type": "string", "nullable": true },
                "effectiveStartDate": { "type": "string", "nullable": true },
                "effectiveEndDate": { "type": "string", "nullable": true },
                "officialUrl": { "type": "string", "nullable": true }
              }
            }""";

    /** docKind do OCR de cadastro de empresa (cliente/importador). */
    public static final String DOC_KIND_EMPRESA = "CADASTRO_EMPRESA";

    private static final String EMPRESA_RESPONSE_SCHEMA = """
            {
              "type": "object",
              "properties": {
                "razaoSocial": { "type": "string", "nullable": true },
                "nomeFantasia": { "type": "string", "nullable": true },
                "taxId": { "type": "string", "nullable": true },
                "pais": { "type": "string", "nullable": true },
                "cidade": { "type": "string", "nullable": true },
                "endereco": { "type": "string", "nullable": true },
                "contatoNome": { "type": "string", "nullable": true },
                "email": { "type": "string", "nullable": true },
                "telefone": { "type": "string", "nullable": true },
                "website": { "type": "string", "nullable": true }
              }
            }""";

    /**
     * docKind de transcricao generica: o Gemini devolve o texto do documento para o "Preencher com IA" de qualquer
     * tela, que depois mapeia o texto para os campos declarados (saida fechada e validada campo a campo).
     */
    public static final String DOC_KIND_TRANSCRICAO = "TRANSCRICAO";

    private static final String TRANSCRICAO_RESPONSE_SCHEMA = """
            {
              "type": "object",
              "properties": {
                "tipoDocumento": { "type": "string", "nullable": true },
                "texto": { "type": "string", "nullable": true }
              }
            }""";

    @Override
    public AiPromptSpec specFor(AiTask task, String input) {
        String safeInput = input != null ? input : "";
        String version = promptVersion(task);
        if (task == AiTask.OCR_DOCUMENT && safeInput.contains("docKind=" + DOC_KIND_TRANSCRICAO)) {
            return new AiPromptSpec(
                    "Voc\u00ea transcreve documentos de com\u00e9rcio exterior digitalizados (pedidos, proformas, invoices, "
                            + "cartas de cr\u00e9dito, contratos, certificados, laudos, cadastros, cart\u00f5es CNPJ). Transcreva "
                            + "fielmente TODO o texto leg\u00edvel, mantendo r\u00f3tulos e valores lado a lado (ex.: \"Incoterm: FOB\"), "
                            + "tabelas linha a linha e datas como escritas. N\u00c3O resuma, N\u00c3O traduza, N\u00c3O invente. "
                            + "tipoDocumento \u00e9 o tipo identificado (ex.: \"Carta de Cr\u00e9dito MT700\") ou null.",
                    "Transcreva o documento anexado. M\u00e1ximo de 15000 caracteres:\n" + safeInput,
                    TRANSCRICAO_RESPONSE_SCHEMA,
                    version + "-transcricao");
        }
        if (task == AiTask.OCR_DOCUMENT && safeInput.contains("docKind=" + DOC_KIND_EMPRESA)) {
            return new AiPromptSpec(
                    "Voc\u00ea extrai os dados cadastrais de UMA empresa cliente/importadora de um documento digitalizado "
                            + "(cart\u00e3o CNPJ, registro comercial, invoice, proforma ou carta). Em invoice/proforma, a "
                            + "empresa \u00e9 o comprador (buyer/consignee), nunca o exportador. Extraia SOMENTE o que est\u00e1 "
                            + "escrito. N\u00c3O invente nem complete: use null para o que n\u00e3o constar. taxId \u00e9 CNPJ, CPF, "
                            + "VAT, EIN ou registro equivalente como escrito. pais pelo c\u00f3digo ISO2 quando constar, ou "
                            + "pelo nome como escrito.",
                    "Extraia raz\u00e3o social, nome fantasia, identificador fiscal, pa\u00eds, cidade, endere\u00e7o, nome do "
                            + "contato, e-mail, telefone e site da empresa. Campos ausentes devem ser null:\n" + safeInput,
                    EMPRESA_RESPONSE_SCHEMA,
                    version + "-empresa");
        }
        if (task == AiTask.OCR_DOCUMENT && safeInput.contains("docKind=" + DOC_KIND_REGULAMENTACAO)) {
            return new AiPromptSpec(
                    "Voc\u00ea extrai dados de uma regulamenta\u00e7\u00e3o (lei, decreto, resolu\u00e7\u00e3o, portaria, "
                            + "instru\u00e7\u00e3o normativa, norma t\u00e9cnica, acordo comercial ou exig\u00eancia de cliente) "
                            + "digitalizada. Extraia SOMENTE o que est\u00e1 escrito no documento. N\u00c3O invente, deduza "
                            + "nem complete valores ausentes: use null para o que n\u00e3o constar ou estiver ileg\u00edvel. "
                            + "Datas em ISO (yyyy-MM-dd); se a data estiver incompleta ou amb\u00edgua, use null. "
                            + "country \u00e9 o c\u00f3digo ISO2 quando constar, ou o nome como escrito. category em "
                            + "ADUANEIRA, FISCAL, SANITARIA, FITOSSANITARIA, AMBIENTAL, CAMBIAL, SEGURANCA_ALIMENTAR, "
                            + "QUALIDADE, ESG, CERTIFICACOES, ROTULAGEM ou EMBALAGEM, e regulationType em LEI, DECRETO, "
                            + "RESOLUCAO, PORTARIA, INSTRUCAO_NORMATIVA, NORMA_TECNICA, ACORDO_COMERCIAL, "
                            + "POLITICA_INTERNA, EXIGENCIA_CLIENTE ou OUTRO, somente quando o documento permitir "
                            + "identificar com seguran\u00e7a; caso contr\u00e1rio null.",
                    "Extraia da regulamenta\u00e7\u00e3o anexada o n\u00famero oficial, t\u00edtulo, descri\u00e7\u00e3o, "
                            + "pa\u00eds, \u00f3rg\u00e3o regulador, categoria, tipo, datas de publica\u00e7\u00e3o e vig\u00eancia e "
                            + "a URL oficial. Campos ausentes devem ser null:\n" + safeInput,
                    REGULAMENTACAO_RESPONSE_SCHEMA,
                    version + "-regulamentacao");
        }
        if (task == AiTask.OCR_DOCUMENT && safeInput.contains("docKind=" + DOC_KIND_LICENCA)) {
            return new AiPromptSpec(
                    "Voc\u00ea extrai dados de uma licen\u00e7a regulat\u00f3ria de exporta\u00e7\u00e3o digitalizada "
                            + "(licen\u00e7a de exporta\u00e7\u00e3o, registro especial, sanit\u00e1ria, fitossanit\u00e1ria, "
                            + "ambiental ou de produtos controlados). Extraia SOMENTE o que est\u00e1 escrito no "
                            + "documento. N\u00c3O invente, deduza nem complete valores ausentes: use null para o que "
                            + "n\u00e3o constar ou estiver ileg\u00edvel. Datas em ISO (yyyy-MM-dd); se a data estiver "
                            + "incompleta ou amb\u00edgua, use null. Pa\u00eds de destino pelo c\u00f3digo ISO2 quando "
                            + "constar, ou pelo nome como escrito. regulatoryBody \u00e9 a sigla ou nome do "
                            + "\u00f3rg\u00e3o emissor.",
                    "Extraia da licen\u00e7a anexada o n\u00famero oficial, o \u00f3rg\u00e3o regulador, o produto, "
                            + "o pa\u00eds de destino, a data de emiss\u00e3o e a validade. Campos ausentes devem "
                            + "ser null:\n" + safeInput,
                    LICENCA_RESPONSE_SCHEMA,
                    version + "-licenca");
        }
        if (task == AiTask.OCR_DOCUMENT && safeInput.contains("docKind=" + DOC_KIND_BL)) {
            return new AiPromptSpec(
                    "Você extrai dados de um Bill of Lading (conhecimento de embarque marítimo) digitalizado. "
                            + "Extraia SOMENTE o que está escrito no documento. NÃO invente, deduza nem complete "
                            + "valores ausentes: use null para o que não constar ou estiver ilegível. Datas em ISO "
                            + "(yyyy-MM-dd). Containers exatamente no formato lido (ex.: MSKU1234567), um por item "
                            + "da lista. Peso bruto em kg e medição em m³, com ponto decimal. type deve ser OBL "
                            + "(Original Bill of Lading), SWB (Sea Waybill), TBL (Telex Release) ou null. "
                            + "freightTerms deve ser PREPAID, COLLECT ou null.",
                    "Extraia os dados do Bill of Lading anexado (número, tipo, shipper, consignee, notify party, "
                            + "navio, viagem, portos, containers, carga, peso, medição, frete e datas). "
                            + "Campos ausentes devem ser null:\n" + safeInput,
                    BL_RESPONSE_SCHEMA,
                    version + "-bl");
        }
        if (task == AiTask.OCR_DOCUMENT && safeInput.contains("docKind=" + DOC_KIND_PACK)) {
            return new AiPromptSpec(
                    "Você extrai dados de um Packing List (romaneio de embarque) digitalizado. "
                            + "Extraia SOMENTE o que está escrito no documento. NÃO invente, deduza nem complete "
                            + "valores ausentes. Pesos em quilos (kg), com ponto decimal.",
                    "Extraia a referência, os pesos totais bruto e líquido e as linhas (sku, quantity, "
                            + "grossWeightKg, netWeightKg) do packing list anexado:\n" + safeInput,
                    PACK_RESPONSE_SCHEMA,
                    version + "-pack");
        }
        if (task == AiTask.OCR_DOCUMENT && safeInput.contains("docKind=" + DOC_KIND_CERT)) {
            return new AiPromptSpec(
                    "Você extrai dados de um certificado de exportação digitalizado (fitossanitário, origem, "
                            + "sanitário, qualidade, halal, kosher, orgânico, fumigação ou análise laboratorial). "
                            + "Extraia SOMENTE o que está escrito no documento. NÃO invente, deduza nem complete "
                            + "valores ausentes: use null para o que não constar ou estiver ilegível. Datas em ISO "
                            + "(yyyy-MM-dd); NCM só com dígitos; país pelo código ISO2 quando possível. "
                            + "certificateType deve ser um de: FITOSSANITARIO, ORIGEM, QUALIDADE, "
                            + "ANALISE_LABORATORIAL, HALAL, KOSHER, ORGANICO, SANITARIO, FUMIGACAO, ou null.",
                    "Extraia os dados do certificado anexado. Campos ausentes devem ser null:\n" + safeInput,
                    CERT_RESPONSE_SCHEMA,
                    version + "-cert");
        }        if (task == AiTask.OCR_DOCUMENT && safeInput.contains("docKind=" + DOC_KIND_RE)) {
            return new AiPromptSpec(
                    "Voc\u00ea extrai dados de um Registro de Exporta\u00e7\u00e3o (RE) legado digitalizado. "
                            + "Extraia SOMENTE o que est\u00e1 escrito no documento. N\u00c3O invente, "
                            + "deduza nem complete valores ausentes: use null para qualquer campo "
                            + "que n\u00e3o conste ou esteja ileg\u00edvel. Datas em ISO (yyyy-MM-dd); "
                            + "CNPJ apenas com d\u00edgitos; pa\u00eds por nome ou c\u00f3digo ISO conforme o documento.",
                    "Extraia os dados do Registro de Exporta\u00e7\u00e3o anexado (cabe\u00e7alho e itens). "
                            + "Campos ausentes devem ser null:\n" + safeInput,
                    RE_RESPONSE_SCHEMA,
                    version + "-re");
        }
        return switch (task) {
            case NCM_CLASSIFICATION -> new AiPromptSpec(
                    "Você é um classificador fiscal. Classifique o produto na NCM e devolva "
                            + "o código, a confiança (0 a 1), uma justificativa concisa e as "
                            + "alternativas plausíveis. Responda em pt-BR, de forma objetiva.",
                    "Classifique a NCM do produto a seguir, informando código, confiança, "
                            + "justificativa e alternativas:\n" + safeInput,
                    // Structured JSON schema (ncm, confidence, rationale, alternatives[]).
                    // When present, the Vertex adapter sets responseMimeType=application/json
                    // + responseSchema so the provider returns structured JSON that
                    // StructuredOutputParser can parse/validate (task 3.1).
                    NCM_RESPONSE_SCHEMA,
                    version);
            case DOCUMENT_SUMMARY -> new AiPromptSpec(
                    "Você resume documentos de comércio exterior.",
                    "Resuma o documento a seguir:\n" + safeInput,
                    null,
                    version);
            case TRANSLATION -> new AiPromptSpec(
                    "Você é um tradutor técnico.",
                    "Traduza o texto a seguir:\n" + safeInput,
                    null,
                    version);
            case RISK_ANALYSIS -> new AiPromptSpec(
                    "Você analisa riscos de operações de exportação.",
                    "Analise os riscos no conteúdo a seguir:\n" + safeInput,
                    null,
                    version);
            case DOCUMENT_EXTRACTION -> new AiPromptSpec(
                    "Você extrai dados estruturados de documentos de comércio exterior.",
                    "Extraia os dados estruturados do documento a seguir:\n" + safeInput,
                    // Response JSON schema mirroring CommercialInvoiceDto (task 9.2).
                    // When present, the Vertex adapter sets responseMimeType=application/json
                    // + responseSchema so the provider returns structured JSON.
                    INVOICE_RESPONSE_SCHEMA,
                    version);
            case CHAT -> new AiPromptSpec(
                    null,
                    safeInput,
                    null,
                    version);
            case TRANSPORT_SIMULATION -> new AiPromptSpec(
                    "Você é um especialista em logística de exportação. Recomende a melhor "
                            + "transportadora, modal e rota para a operação informada, com "
                            + "justificativa objetiva. Responda em pt-BR, de forma objetiva.",
                    "Com base nos dados de transporte a seguir, recomende a melhor opção "
                            + "(transportadora, modal, rota) com justificativa e, quando possível, "
                            + "prazo e custo estimados:\n" + safeInput,
                    // Structured JSON schema (carrier, modal, route, rationale,
                    // estimatedTransitDays?, estimatedCost?). When present, the Vertex
                    // adapter sets responseMimeType=application/json + responseSchema so
                    // the provider returns structured JSON that StructuredOutputParser
                    // can parse/validate (task 5.2).
                    TRANSPORT_RESPONSE_SCHEMA,
                    version);
            case EXPORT_NL_CREATION -> new AiPromptSpec(
                    "Você é um assistente que estrutura uma operação de exportação a partir "
                            + "de um comando em linguagem natural. Responda em pt-BR e deixe "
                            + "claro que o resultado é um rascunho para revisão humana.",
                    "Estruture um rascunho de exportação a partir do comando em linguagem "
                            + "natural a seguir, preenchendo os campos conhecidos:\n" + safeInput,
                    // Structured JSON schema (incoterm, origin, destination, product,
                    // ncm?, quantity, unit, notes). When present, the Vertex adapter sets
                    // responseMimeType=application/json + responseSchema so the provider
                    // returns structured JSON that StructuredOutputParser can
                    // parse/validate into an ExportDraft for human review (task 7.2).
                    EXPORT_NL_RESPONSE_SCHEMA,
                    version);
            case OCR_DOCUMENT -> new AiPromptSpec(
                    "Você extrai dados estruturados de documentos digitalizados de comércio exterior (OCR).",
                    "Extraia os dados estruturados do documento anexado:\n" + safeInput,
                    // Same shape as DOCUMENT_EXTRACTION (invoiceNumber, totalAmount,
                    // currency, incoterm, lines[sku, quantity, unitPrice]): OCR reads
                    // the same invoice/packing fields. The binary content is read by
                    // the provider via fileData; this text is instruction/complement.
                    // When present, the Vertex adapter sets responseMimeType=application/json
                    // + responseSchema so the provider returns structured JSON (task 10.4).
                    INVOICE_RESPONSE_SCHEMA,
                    version);
        };
    }

    @Override
    public String promptVersion(AiTask task) {
        // NCM moved to a structured JSON schema (task 3.2); bump the version so any
        // cached entry keyed by the old v1 prompt is invalidated.
        if (task == AiTask.NCM_CLASSIFICATION) {
            return "v2-ncm_classification";
        }
        return "v1-" + task.name().toLowerCase();
    }
}
