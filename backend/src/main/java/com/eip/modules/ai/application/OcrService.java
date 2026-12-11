package com.eip.modules.ai.application;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.slf4j.MDC;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.eip.modules.ai.application.extraction.CommercialInvoiceDto;
import com.eip.modules.ai.application.extraction.InvoiceLineDto;
import com.eip.modules.ai.application.extraction.CertificadoExportacaoDto;
import com.eip.modules.ai.application.extraction.RegistroExportacaoDto;
import com.eip.modules.ai.domain.model.AiExecutionPolicy;
import com.eip.modules.ai.domain.model.AiLedgerEntry;
import com.eip.modules.ai.domain.model.AiModel;
import com.eip.modules.ai.domain.model.AiOutcome;
import com.eip.modules.ai.domain.model.AiPromptSpec;
import com.eip.modules.ai.domain.model.AiRequest;
import com.eip.modules.ai.domain.model.AiResult;
import com.eip.modules.ai.domain.model.AiTask;
import com.eip.modules.ai.domain.port.in.OcrExtractionUseCase;
import com.eip.modules.ai.domain.port.out.AiExecutionPolicyResolver;
import com.eip.modules.ai.domain.port.out.AiGatewayPort;
import com.eip.modules.ai.domain.port.out.AiPriceCatalogPort;
import com.eip.modules.ai.domain.port.out.AiPromptRegistry;
import com.eip.modules.ai.domain.port.out.AiUsageLedgerPort;
import com.eip.modules.ai.domain.port.out.QuotaPort;
import com.eip.platform.error.BusinessRuleException;
import com.eip.platform.outbox.OutboxPublisher;
import com.eip.platform.tenant.OrganizationContext;
import com.eip.platform.tenant.OrganizationContextHolder;
import com.fasterxml.jackson.databind.ObjectMapper;

import lombok.RequiredArgsConstructor;

/**
 * Serviço de aplicação para a extração estruturada de documentos via OCR
 * multimodal. Espelha EXATAMENTE o pipeline de {@code AiHubService.analyze}:
 * resolve o modelo para a task fixa {@link AiTask#OCR_DOCUMENT}, confere a
 * franquia de IA do tenant, executa o gateway multimodal (lendo o binário do
 * object storage), valida a extração, mede o uso no ledger e registra o desfecho
 * — tudo em uma única transação. Em caso de falha, persiste o desfecho FAILURE
 * em transação separada e relança a exceção para o mapeamento HTTP correto
 * (Requisitos 17.3, 17.4, 17.6, 17.7, 17.9).
 */
@Service
@RequiredArgsConstructor
public class OcrService implements OcrExtractionUseCase {

    private static final String AGGREGATE_TYPE = "AiUsage";
    private static final String OCR_FEATURE = "OCR";
    /** Limiar de revisão humana: abaixo deste score a extração exige revisão. */
    private static final int REVIEW_THRESHOLD = 70;
    /** Número de campos-chave considerados no cálculo do score de completude. */
    private static final int KEY_FIELDS = 5;
    /** Tolerância na comparação entre a soma das linhas e o total declarado. */
    private static final BigDecimal AMOUNT_TOLERANCE = new BigDecimal("0.01");

    private final AiExecutionPolicyResolver policyResolver;
    private final AiPromptRegistry promptRegistry;
    private final AiGatewayPort gateway;
    private final ExtractionResultValidator extractionValidator;
    private final AiUsageLedgerPort ledger;
    private final AiPriceCatalogPort priceCatalog;
    private final QuotaPort quota;
    private final OutboxPublisher outbox;
    private final AiCallLogger aiCallLogger;
    private final ObjectMapper objectMapper;

    private static OrganizationContext ctx() {
        return OrganizationContextHolder.current();
    }    /** Configuracoes do Tenant (opcional para manter os testes que constroem o servico manualmente). */
    private com.eip.platform.config.ConfiguracoesTenant configuracoes;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void setConfiguracoes(com.eip.platform.config.ConfiguracoesTenant c) {
        this.configuracoes = c;
    }
    @Override
    @Transactional
    public OcrExtractionView extract(OcrCommand cmd) {
        if (configuracoes != null && !configuracoes.ativo(com.eip.platform.config.ConfiguracoesTenant.Chaves.OCR_ATIVO, true)) {
            throw new IllegalStateException("OCR de documentos desativado nas Configura\u00e7\u00f5es do Sistema");
        }
        OrganizationContext context = ctx();
        UUID org = context.organizationId().value();
        UUID userId = context.userId();
        AiTask task = AiTask.OCR_DOCUMENT;

        if (!quota.hasRemaining(org, OCR_FEATURE)) {
            throw new AiQuotaExceededException(
                    "Franquia de páginas OCR esgotada. Adquira um pacote para continuar.");
        }

        // Policy e prompt são resolvidos aqui, na camada de aplicação — nunca em
        // controllers e nunca no adapter do provedor (como no AiHubService).
        AiExecutionPolicy policy = policyResolver.resolve(task);
        AiModel model = policy.model();
        String inputText = "docKind=" + cmd.docKind();
        AiPromptSpec prompt = promptRegistry.specFor(task, inputText);
        AiRequest request = new AiRequest(task, inputText, org, userId);

        // O provedor lê o binário diretamente da URI de storage. Quando em cloud, o
        // storageKey já chega como URI completa (gs://bucket/key); caso contrário
        // (mock/local) o próprio storageKey é usado como referência.
        // TODO: no profile cloud o bucket vem de config; aqui aceitamos que o
        // storageKey já é a URI completa gs://bucket/key.
        String storageUri = cmd.storageKey();
        AiGatewayPort.StorageRef storageRef = new AiGatewayPort.StorageRef(storageUri, cmd.mediaType());

        try {
            AiResult result = gateway.runMultimodal(model, request, policy, prompt, storageRef);

            // A extração é validada ANTES de qualquer persistência: uma invoice
            // inválida lança erro aqui (→ 422), reusando o validador existente.
            Object extraction;
            int completenessScore;
            List<String> discrepancies;
            if (DefaultAiPromptRegistry.DOC_KIND_TRANSCRICAO.equals(cmd.docKind())) {
                Map<String, String> tr = extractionValidator.validateTranscricao(result.output());
                extraction = tr;
                completenessScore = tr.get("texto") == null || tr.get("texto").isBlank() ? 0 : 100;
                discrepancies = new ArrayList<>();
            } else if (DefaultAiPromptRegistry.DOC_KIND_CERT.equals(cmd.docKind())) {
                CertificadoExportacaoDto cert = extractionValidator.validateCertificado(result.output());
                extraction = cert;
                completenessScore = certCompletenessScore(cert);
                discrepancies = detectCertDiscrepancies(cert);
            } else if (DefaultAiPromptRegistry.DOC_KIND_EMPRESA.equals(cmd.docKind())) {
                com.eip.modules.ai.application.extraction.EmpresaExtracaoDto emp =
                        extractionValidator.validateEmpresa(result.output());
                extraction = emp;
                completenessScore = preenchidos(emp.razaoSocial(), emp.taxId(), emp.pais(), emp.endereco(),
                        emp.email(), emp.telefone());
                discrepancies = new ArrayList<>();
            } else if (DefaultAiPromptRegistry.DOC_KIND_REGULAMENTACAO.equals(cmd.docKind())) {
                com.eip.modules.ai.application.extraction.RegulamentacaoExtracaoDto reg =
                        extractionValidator.validateRegulamentacao(result.output());
                extraction = reg;
                completenessScore = preenchidos(reg.officialNumber(), reg.title(), reg.country(),
                        reg.regulatoryBody(), reg.effectiveStartDate(), reg.officialUrl());
                discrepancies = new ArrayList<>();
                try {
                    if (reg.effectiveStartDate() != null && reg.effectiveEndDate() != null
                            && java.time.LocalDate.parse(reg.effectiveEndDate())
                                    .isBefore(java.time.LocalDate.parse(reg.effectiveStartDate()))) {
                        discrepancies.add("Fim da vig\u00eancia anterior ao in\u00edcio.");
                    }
                } catch (java.time.format.DateTimeParseException e) {
                    discrepancies.add("Datas da regulamenta\u00e7\u00e3o ileg\u00edveis ou fora do formato ISO.");
                }
            } else if (DefaultAiPromptRegistry.DOC_KIND_LICENCA.equals(cmd.docKind())) {
                com.eip.modules.ai.application.extraction.LicencaExtracaoDto lic =
                        extractionValidator.validateLicenca(result.output());
                extraction = lic;
                completenessScore = licencaCompletenessScore(lic);
                discrepancies = detectLicencaDiscrepancies(lic);
            } else if (DefaultAiPromptRegistry.DOC_KIND_BL.equals(cmd.docKind())) {
                com.eip.modules.ai.application.extraction.BillOfLadingDto bl =
                        extractionValidator.validateBillOfLading(result.output());
                extraction = bl;
                completenessScore = blCompletenessScore(bl);
                discrepancies = detectBlDiscrepancies(bl);
            } else if (DefaultAiPromptRegistry.DOC_KIND_PACK.equals(cmd.docKind())) {
                com.eip.modules.ai.application.extraction.PackingListDto pack =
                        extractionValidator.validatePackingList(result.output());
                extraction = pack;
                completenessScore = 100;
                discrepancies = new ArrayList<>();
            } else if (DefaultAiPromptRegistry.DOC_KIND_RE.equals(cmd.docKind())) {
                RegistroExportacaoDto re = extractionValidator.validateRegistroExportacao(result.output());
                extraction = re;
                completenessScore = reCompletenessScore(re);
                discrepancies = detectReDiscrepancies(re);
            } else {
                extractionValidator.validateInvoice(result.output());
                CommercialInvoiceDto invoice = parseInvoice(result.output());
                extraction = invoice;
                completenessScore = completenessScore(invoice);
                discrepancies = detectDiscrepancies(invoice);
            }
            boolean needsReview = completenessScore < REVIEW_THRESHOLD;

            // Desserializa a extração para compor a view e calcular a completude.

            // FinOps: provider_cost é calculado aqui, na camada de aplicação, a
            // partir da fonte de preços versionada — nunca no adapter Vertex.
            BigDecimal cost = priceCatalog.providerCost(result.provider(), result.model(), result);

            String requestId = UUID.randomUUID().toString();
            ledger.record(org, userId, task, result, requestId, cost);
            aiCallLogger.logSuccess(task, result);
            ledger.recordOutcome(new AiLedgerEntry(org, userId, task, requestId,
                    MDC.get("traceId"), AiOutcome.SUCCESS, null, result, cost));
            outbox.record(AGGREGATE_TYPE, requestId, org, "IaUtilizada", usagePayload(task, result));

            return new OcrExtractionView(cmd.docKind(), extraction, completenessScore,
                    discrepancies, needsReview, result.provider(), result.model(), result.ocrPages());
        } catch (RuntimeException ex) {
            // Desfecho FAILURE: classifica, loga (redigido) e persiste a linha FAILURE
            // em transação SEPARADA para sobreviver ao rollback do relançamento. A
            // exceção é relançada inalterada para o AiExceptionHandler mapeá-la ao
            // status HTTP correto.
            String cat = AiFailureCategory.of(ex);
            aiCallLogger.logFailure(task, cat, ex);
            ledger.recordFailureOutcome(new AiLedgerEntry(org, userId, task,
                    UUID.randomUUID().toString(), MDC.get("traceId"), AiOutcome.FAILURE, cat, null, null));
            throw ex;
        }
    }

    private CommercialInvoiceDto parseInvoice(String output) {
        try {
            return objectMapper.readValue(output, CommercialInvoiceDto.class);
        } catch (com.fasterxml.jackson.core.JsonProcessingException ex) {
            // Não deveria ocorrer: validateInvoice já garantiu a forma de invoice.
            // Reusa a mesma exceção do validador existente (mapeada no AiExceptionHandler).
            throw new BusinessRuleException(
                    "Extracao de OCR invalida: JSON nao pode ser interpretado ("
                            + ex.getOriginalMessage() + ")");
        }
    }

    /**
     * Score de completude (0..100): razão de campos-chave presentes/não-nulos
     * sobre o total ({@value #KEY_FIELDS}) do {@link CommercialInvoiceDto}
     * (invoiceNumber, totalAmount, currency, incoterm, lines não-vazio),
     * multiplicada por 100. Determinístico e simples.
     */
    private int completenessScore(CommercialInvoiceDto dto) {
        int present = 0;
        if (dto.invoiceNumber() != null && !dto.invoiceNumber().isBlank()) {
            present++;
        }
        if (dto.totalAmount() != null) {
            present++;
        }
        if (dto.currency() != null && !dto.currency().isBlank()) {
            present++;
        }
        if (dto.incoterm() != null && !dto.incoterm().isBlank()) {
            present++;
        }
        if (dto.lines() != null && !dto.lines().isEmpty()) {
            present++;
        }
        return present * 100 / KEY_FIELDS;
    }

    /**
     * Detecta divergências de forma pragmática: linhas ausentes/vazias e, quando
     * há linhas, a soma de {@code quantity * unitPrice} comparada ao
     * {@code totalAmount} declarado (além da tolerância). Lista vazia quando tudo bate.
     */
    private List<String> detectDiscrepancies(CommercialInvoiceDto dto) {
        List<String> discrepancies = new ArrayList<>();
        if (dto.lines() == null || dto.lines().isEmpty()) {
            discrepancies.add("Documento sem linhas de itens.");
            return discrepancies;
        }
        BigDecimal linesTotal = BigDecimal.ZERO;
        for (InvoiceLineDto line : dto.lines()) {
            if (line.quantity() != null && line.unitPrice() != null) {
                linesTotal = linesTotal.add(line.quantity().multiply(line.unitPrice()));
            }
        }
        if (dto.totalAmount() != null
                && dto.totalAmount().subtract(linesTotal).abs().compareTo(AMOUNT_TOLERANCE) > 0) {
            discrepancies.add("Valor total diverge da soma das linhas.");
        }
        return discrepancies;
    }

    /** Completude do RE: 8 campos-chave de cabecalho + itens com NCM e quantidade. */
    static int reCompletenessScore(RegistroExportacaoDto dto) {
        int total = 9;
        int present = 0;
        for (String s : new String[] {dto.reNumber(), dto.exporterName(), dto.exporterCnpj(),
                dto.destinationCountry(), dto.incoterm(), dto.portOrigin(), dto.currency()}) {
            if (s != null && !s.isBlank()) {
                present++;
            }
        }
        if (dto.totalValue() != null) {
            present++;
        }
        if (dto.lines() != null && !dto.lines().isEmpty()) {
            present++;
        }
        return present * 100 / total;
    }

    /** Divergencias do RE: sem itens, itens sem NCM/quantidade e soma dos itens vs total. */
    static List<String> detectReDiscrepancies(RegistroExportacaoDto dto) {
        List<String> out = new ArrayList<>();
        if (dto.lines() == null || dto.lines().isEmpty()) {
            out.add("Documento sem linhas de itens.");
            return out;
        }
        BigDecimal sum = BigDecimal.ZERO;
        boolean allValues = true;
        int i = 0;
        for (RegistroExportacaoDto.Line l : dto.lines()) {
            i++;
            if (l.ncm() == null || l.ncm().isBlank()) {
                out.add("Item " + i + " sem NCM.");
            }
            if (l.quantity() == null) {
                out.add("Item " + i + " sem quantidade.");
            }
            if (l.value() == null) {
                allValues = false;
            } else {
                sum = sum.add(l.value());
            }
            if (l.netWeightKg() != null && l.grossWeightKg() != null
                    && l.netWeightKg().compareTo(l.grossWeightKg()) > 0) {
                out.add("Item " + i + " com peso liquido maior que o bruto.");
            }
        }
        if (allValues && dto.totalValue() != null
                && dto.totalValue().subtract(sum).abs().compareTo(AMOUNT_TOLERANCE) > 0) {
            out.add("Valor total diverge da soma das linhas.");
        }
        return out;
    }

    private static String usagePayload(AiTask task, AiResult result) {
        return "{\"task\":\"" + task.name()
                + "\",\"provider\":\"" + result.provider()
                + "\",\"model\":\"" + result.model()
                + "\",\"inputUnits\":" + result.inputUnits()
                + ",\"outputUnits\":" + result.outputUnits()
                + ",\"ocrPages\":" + result.ocrPages() + "}";
    }

    /** Completude do BL: numero, shipper, consignee, navio, portos, peso bruto e emissao (pesos iguais). */
    static int blCompletenessScore(com.eip.modules.ai.application.extraction.BillOfLadingDto d) {
        String[] f = {d.blNumber(), d.shipper(), d.consignee(), d.vessel(), d.portLoading(), d.portDischarge(),
                d.grossWeightKg() == null ? null : "x", d.issueDate()};
        int filled = 0;
        for (String s : f) {
            if (s != null && !s.isBlank()) {
                filled++;
            }
        }
        return Math.round(100f * filled / f.length);
    }

    /** Divergencias do BL: containers fora do padrao ISO 6346, embarque a bordo apos a emissao, peso &lt;= 0. */
    static List<String> detectBlDiscrepancies(com.eip.modules.ai.application.extraction.BillOfLadingDto d) {
        List<String> out = new java.util.ArrayList<>();
        if (d.containers() != null) {
            for (String c : d.containers()) {
                String n = c == null ? "" : c.replaceAll("[\\s\\-.]", "").toUpperCase();
                if (!n.matches("[A-Z]{4}\\d{7}")) {
                    out.add("Container \"" + c + "\" fora do padrão ISO 6346 (4 letras + 7 dígitos).");
                }
            }
        }
        try {
            if (d.issueDate() != null && d.shippedOnBoard() != null
                    && java.time.LocalDate.parse(d.shippedOnBoard()).isAfter(java.time.LocalDate.parse(d.issueDate()))) {
                out.add("Embarque a bordo posterior à data de emissão.");
            }
        } catch (java.time.format.DateTimeParseException e) {
            out.add("Datas do BL ilegíveis ou fora do formato ISO.");
        }
        if (d.grossWeightKg() != null && d.grossWeightKg().signum() <= 0) {
            out.add("Peso bruto menor ou igual a zero.");
        }
        return out;
    }

    /** Percentual (0..100) de campos preenchidos, com pesos iguais. */
    static int preenchidos(String... campos) {
        int n = 0;
        for (String s : campos) {
            if (s != null && !s.isBlank()) {
                n++;
            }
        }
        return campos.length == 0 ? 0 : Math.round(100f * n / campos.length);
    }

    /** Completude da licenca: numero oficial, orgao, produto, pais, emissao e validade (pesos iguais). */
    static int licencaCompletenessScore(com.eip.modules.ai.application.extraction.LicencaExtracaoDto d) {
        String[] f = {d.officialNumber(), d.regulatoryBody(), d.productName(), d.destinationCountry(),
                d.issueDate(), d.expiryDate()};
        int filled = 0;
        for (String s : f) {
            if (s != null && !s.isBlank()) {
                filled++;
            }
        }
        return Math.round(100f * filled / f.length);
    }

    /** Divergencias da licenca: validade anterior a emissao e datas fora do formato ISO. */
    static List<String> detectLicencaDiscrepancies(com.eip.modules.ai.application.extraction.LicencaExtracaoDto d) {
        List<String> out = new java.util.ArrayList<>();
        try {
            if (d.issueDate() != null && d.expiryDate() != null
                    && java.time.LocalDate.parse(d.expiryDate()).isBefore(java.time.LocalDate.parse(d.issueDate()))) {
                out.add("Validade anterior \u00e0 data de emiss\u00e3o.");
            }
        } catch (java.time.format.DateTimeParseException e) {
            out.add("Datas da licen\u00e7a ileg\u00edveis ou fora do formato ISO.");
        }
        return out;
    }

    /** Completude do certificado: numero, tipo, orgao, emissao, validade e produto (pesos iguais). */
    static int certCompletenessScore(CertificadoExportacaoDto d) {
        String[] f = {d.certificateNumber(), d.certificateType(), d.issuingAuthority(), d.issueDate(),
                d.expiryDate(), d.productName()};
        int filled = 0;
        for (String s : f) {
            if (s != null && !s.isBlank()) {
                filled++;
            }
        }
        return Math.round(100f * filled / f.length);
    }

    static List<String> detectCertDiscrepancies(CertificadoExportacaoDto d) {
        List<String> out = new java.util.ArrayList<>();
        try {
            if (d.issueDate() != null && d.expiryDate() != null
                    && java.time.LocalDate.parse(d.expiryDate()).isBefore(java.time.LocalDate.parse(d.issueDate()))) {
                out.add("Validade anterior à data de emissão.");
            }
        } catch (java.time.format.DateTimeParseException e) {
            out.add("Datas do certificado ilegíveis ou fora do formato ISO.");
        }
        if (d.ncm() != null && !d.ncm().replaceAll("\\D", "").matches("\\d{8}")) {
            out.add("NCM extraído não tem 8 dígitos.");
        }
        return out;
    }}
