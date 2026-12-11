package com.eip.modules.compliance.application;

import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;

import com.eip.modules.ai.application.AiQuotaExceededException;
import com.eip.modules.ai.domain.port.in.OcrExtractionUseCase;
import com.eip.modules.ai.domain.port.in.OcrExtractionUseCase.OcrCommand;
import com.eip.modules.ai.domain.port.in.OcrExtractionUseCase.OcrExtractionView;
import com.eip.modules.compliance.ai.ComplianceAiService;
import com.eip.modules.compliance.ai.ComplianceAiService.Insight;
import com.eip.modules.compliance.ai.ComplianceInsightKind;
import com.eip.modules.compliance.domain.model.ComplianceException;
import com.eip.modules.compliance.domain.model.RegulamentacaoCategoria;
import com.eip.modules.compliance.domain.model.RegulamentacaoTipo;
import com.eip.modules.compliance.domain.port.out.RegulamentacaoPort;
import com.eip.modules.compliance.domain.port.out.RegulamentacaoPort.Arquivo;
import com.eip.modules.compliance.domain.port.out.RegulamentacaoPort.Linha;
import com.eip.modules.document.api.StoragePort;
import com.eip.platform.tenant.OrganizationContextHolder;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Anexos (PDF da norma), OCR "Preencher com IA" e resumo de IA da Tela_Regulamentacoes (Requisitos 2.12, 25, 26 e
 * 31). O binario vai para o Servico_Armazenamento (GCS no profile cloud); o OCR usa o docKind {@code REGULAMENTACAO}
 * do modulo ai (Gemini multimodal, medido na franquia). A IA so sugere: as sugestoes voltam ao formulario para
 * revisao e nada e gravado sem confirmacao do usuario. Chamadas externas ficam fora das transacoes de banco.
 */
@Service
public class RegulamentacaoArquivoService {

    public static final String DOC_KIND = "REGULAMENTACAO";

    private final RegulamentacaoPort port;
    private final RegulamentacaoApplicationService regulamentacoes;
    private final StoragePort storage;
    private final OcrExtractionUseCase ocr;
    private final ComplianceAiService ia;
    private final ObjectMapper mapper;
    private final TransactionOperations tx;

    public RegulamentacaoArquivoService(RegulamentacaoPort port, RegulamentacaoApplicationService regulamentacoes,
            StoragePort storage, OcrExtractionUseCase ocr, ComplianceAiService ia, ObjectMapper mapper,
            TransactionOperations tx) {
        this.port = port;
        this.regulamentacoes = regulamentacoes;
        this.storage = storage;
        this.ocr = ocr;
        this.ia = ia;
        this.mapper = mapper;
        this.tx = tx;
    }

    /**
     * Sugestao de campo do formulario. {@code valor} e o valor pronto para o controle (id do combo, codigo do
     * enum, data ISO ou texto); {@code aviso} explica quando o valor lido nao foi resolvido para um cadastro.
     */
    public record Sugestao(String campo, String textoLido, String valor, String aviso) {
    }

    /** Arquivo enviado antes do cadastro; o id e o nome reconstroem a chave no servidor. */
    public record Rascunho(UUID id, String nome, String contentType, long tamanhoBytes) {
    }

    /** Resultado do OCR; {@code ocrStatus} = CONCLUIDO, FALHA ou SEM_FRANQUIA. */
    public record OcrView(String ocrStatus, int score, boolean needsReview, List<String> mensagens,
            List<Sugestao> sugestoes, Rascunho rascunho, UUID arquivoId) {
    }

    public record Download(String url, Instant expiresAt) {
    }

    // ------------------------------------------------------------ Preencher com IA (antes do cadastro)

    public OcrView preencherComIa(String nomeArquivo, byte[] bytes) {
        UUID org = org();
        String mime = LicencaArquivoValidator.validar(bytes);
        String nome = LicencaArquivoValidator.nomeSeguro(nomeArquivo);
        UUID id = UUID.randomUUID();
        String key = storage.buildKey(org, id, nome);
        String uri = storage.upload(key, bytes, mime);
        Rascunho r = new Rascunho(id, nome, mime, bytes.length);
        return extrair(org, uri != null ? uri : key, mime, r, null);
    }

    /** Vincula ao cadastro o arquivo enviado em "Preencher com IA", validando a chave reconstruida no servidor. */
    public void vincularRascunho(UUID regulamentacaoId, Rascunho r) {
        if (r == null || r.id() == null) {
            return;
        }
        UUID org = org();
        String nome = LicencaArquivoValidator.nomeSeguro(r.nome());
        String key = storage.buildKey(org, r.id(), nome);
        long tamanho = storage.objectSize(key).orElseThrow(() -> ComplianceException.unprocessable(
                "VALIDATION_ERROR", "attachment", "Arquivo enviado n\u00e3o encontrado. Envie novamente."));
        String mime = r.contentType() == null ? "application/pdf" : r.contentType();
        tx.executeWithoutResult(s -> {
            port.inserirArquivo(org, new Arquivo(UUID.randomUUID(), regulamentacaoId, key, null, nome, mime, tamanho,
                    RegulamentacaoPort.OCR_CONCLUIDO, null, usuario(), Instant.now()));
            port.registrarEvento(org, regulamentacaoId, usuario(), "Documento anexado", null, null, nome, null);
        });
    }

    // ------------------------------------------------------------ anexos de regulamentacao existente

    public Arquivo anexar(UUID regulamentacaoId, String nomeArquivo, byte[] bytes) {
        UUID org = org();
        String mime = LicencaArquivoValidator.validar(bytes);
        regulamentacoes.exigir(regulamentacaoId);
        UUID id = UUID.randomUUID();
        String nome = LicencaArquivoValidator.nomeSeguro(nomeArquivo);
        String key = storage.buildKey(org, id, nome);
        String uri = storage.upload(key, bytes, mime);
        Arquivo a = new Arquivo(id, regulamentacaoId, key, uri, nome, mime, bytes.length,
                RegulamentacaoPort.OCR_NAO_EXECUTADO, null, usuario(), Instant.now());
        tx.executeWithoutResult(s -> {
            port.inserirArquivo(org, a);
            port.registrarEvento(org, regulamentacaoId, usuario(), "Documento anexado", null, null, nome, null);
        });
        return a;
    }

    public List<Arquivo> listar(UUID regulamentacaoId) {
        UUID org = org();
        return tx.execute(s -> {
            regulamentacoes.exigir(regulamentacaoId);
            return port.arquivos(org, regulamentacaoId);
        });
    }

    public Download download(UUID regulamentacaoId, UUID arquivoId) {
        UUID org = org();
        Arquivo a = tx.execute(s -> exigirArquivo(org, regulamentacaoId, arquivoId));
        StoragePort.SignedUrl url = storage.signedDownload(a.storageKey());
        return new Download(url.url(), url.expiresAt() == null ? null : url.expiresAt().toInstant());
    }

    /** OCR de um anexo existente: sugestoes para revisao na edicao. */
    public OcrView extrairAnexo(UUID regulamentacaoId, UUID arquivoId) {
        UUID org = org();
        Arquivo a = tx.execute(s -> exigirArquivo(org, regulamentacaoId, arquivoId));
        OcrView v = extrair(org, a.storageUri() != null ? a.storageUri() : a.storageKey(), a.contentType(), null,
                arquivoId);
        String json = toJson(v);
        tx.executeWithoutResult(s -> {
            port.atualizarOcr(org, arquivoId, v.ocrStatus(),
                    RegulamentacaoPort.OCR_CONCLUIDO.equals(v.ocrStatus()) ? json : null);
            port.registrarEvento(org, regulamentacaoId, usuario(), "OCR executado", null, null, null,
                    "{\"arquivoId\":\"" + arquivoId + "\",\"sugestoes\":" + v.sugestoes().size() + "}");
        });
        return v;
    }

    // ------------------------------------------------------------ IA (resumo de impacto)

    /** Resumo textual do resultado do Motor_Impacto (Requisito 4.7); a IA nao calcula nada. */
    public Insight resumoIa(UUID regulamentacaoId) {
        UUID org = org();
        RegulamentacaoApplicationService.Detalhe d = tx.execute(s -> regulamentacoes.detalhe(regulamentacaoId));
        Linha l = d.item().linha();
        Map<String, Object> ind = new LinkedHashMap<>();
        ind.put("numeroOficial", l.numeroOficial());
        ind.put("titulo", l.titulo());
        ind.put("pais", l.paisNome() != null ? l.paisNome() : l.paisCodigo());
        ind.put("orgao", l.orgaoSigla());
        ind.put("categoria", l.categoria());
        ind.put("criticidade", l.criticidade());
        ind.put("statusEfetivo", d.item().statusEfetivo().name());
        ind.put("vigenciaInicio", String.valueOf(l.vigenciaInicio()));
        ind.put("vigenciaFim", l.vigenciaFim() == null ? "Sem data de fim" : l.vigenciaFim().toString());
        ind.put("scoreRisco", d.item().scoreRisco());
        ind.put("exportacoesAfetadas", d.impacto().exportacoesAfetadas().stream().map(x -> x.rotulo()).toList());
        ind.put("embarquesAfetados", d.impacto().embarquesAfetados().stream().map(x -> x.rotulo()).toList());
        ind.put("licencasAfetadas", d.impacto().licencasAfetadas().stream().map(x -> x.rotulo()).toList());
        ind.put("certificadosAfetados", d.impacto().certificadosAfetados().stream().map(x -> x.rotulo()).toList());
        ind.put("custoEstimado", "Sem informa\u00e7\u00e3o");
        ind.put("prazoAdaptacao", "Sem informa\u00e7\u00e3o");
        return ia.generate(org, ComplianceInsightKind.REGULAMENTACAO, regulamentacaoId, ind);
    }

    // ------------------------------------------------------------ OCR e resolucao de campos

    private OcrView extrair(UUID org, String ref, String mime, Rascunho rascunho, UUID arquivoId) {
        OcrExtractionView r;
        try {
            r = ocr.extract(new OcrCommand(ref, mime, DOC_KIND));
        } catch (AiQuotaExceededException e) {
            return new OcrView(RegulamentacaoPort.OCR_SEM_FRANQUIA, 0, true,
                    List.of("Franquia de OCR esgotada. Preencha o formul\u00e1rio manualmente ou tente ap\u00f3s a "
                            + "renova\u00e7\u00e3o."), List.of(), rascunho, arquivoId);
        } catch (RuntimeException e) {
            return new OcrView(RegulamentacaoPort.OCR_FALHA, 0, true,
                    List.of("N\u00e3o foi poss\u00edvel ler o documento por OCR. Preencha manualmente ou tente "
                            + "novamente mais tarde."), List.of(), rascunho, arquivoId);
        }
        @SuppressWarnings("unchecked")
        Map<String, Object> ex = r.extraction() == null ? Map.of() : mapper.convertValue(r.extraction(), Map.class);
        List<String> mensagens = new ArrayList<>(r.discrepancies() == null ? List.of() : r.discrepancies());
        List<Sugestao> sugestoes = tx.execute(s -> resolver(org, ex));
        return new OcrView(RegulamentacaoPort.OCR_CONCLUIDO, r.completenessScore(), r.needsReview(),
                List.copyOf(mensagens), sugestoes, rascunho, arquivoId);
    }

    /** Converte o texto lido em valores do formulario; cadastros (pais, orgao) viram ids de combo. */
    private List<Sugestao> resolver(UUID org, Map<String, Object> ex) {
        List<Sugestao> out = new ArrayList<>();
        texto(out, ex, "officialNumber", 200);
        texto(out, ex, "title", 300);
        texto(out, ex, "description", 4000);
        String paisLido = str(ex.get("country"));
        String pais = null;
        if (paisLido != null) {
            pais = port.paisPorNomeOuCodigo(paisLido).orElse(null);
            out.add(new Sugestao("country", paisLido, pais,
                    pais == null ? "Pa\u00eds n\u00e3o encontrado no cadastro; selecione manualmente." : null));
        }
        String orgaoLido = str(ex.get("regulatoryBody"));
        if (orgaoLido != null) {
            UUID orgao = port.orgaoPorSigla(org, orgaoLido, pais).orElse(null);
            out.add(new Sugestao("regulatoryBodyId", orgaoLido, orgao == null ? null : orgao.toString(),
                    orgao == null ? "\u00d3rg\u00e3o n\u00e3o encontrado no cadastro; selecione manualmente." : null));
        }
        enumeracao(out, ex, "category", RegulamentacaoCategoria.class);
        enumeracao(out, ex, "regulationType", RegulamentacaoTipo.class);
        data(out, ex, "publicationDate");
        data(out, ex, "effectiveStartDate");
        data(out, ex, "effectiveEndDate");
        String url = str(ex.get("officialUrl"));
        if (url != null) {
            boolean ok = RegulamentacaoApplicationService.urlValida(url);
            out.add(new Sugestao("officialUrl", url, ok ? url : null, ok ? null : "URL inv\u00e1lida no documento."));
        }
        return List.copyOf(out);
    }

    private static void texto(List<Sugestao> out, Map<String, Object> ex, String campo, int max) {
        String v = str(ex.get(campo));
        if (v != null) {
            out.add(new Sugestao(campo, v, v.length() > max ? v.substring(0, max) : v, null));
        }
    }

    private static <E extends Enum<E>> void enumeracao(List<Sugestao> out, Map<String, Object> ex, String campo,
            Class<E> tipo) {
        String v = str(ex.get(campo));
        if (v == null) {
            return;
        }
        String norm = RegulamentacaoApplicationService.normalizar(v).toUpperCase(Locale.ROOT).replace(' ', '_');
        String valor = null;
        for (E e : tipo.getEnumConstants()) {
            if (e.name().equals(norm)) {
                valor = e.name();
            }
        }
        out.add(new Sugestao(campo, v, valor, valor == null ? "Valor n\u00e3o reconhecido; selecione manualmente."
                : null));
    }

    private static void data(List<Sugestao> out, Map<String, Object> ex, String campo) {
        String v = str(ex.get(campo));
        if (v == null) {
            return;
        }
        try {
            out.add(new Sugestao(campo, v, LocalDate.parse(v).toString(), null));
        } catch (DateTimeParseException e) {
            out.add(new Sugestao(campo, v, null, "Data ileg\u00edvel; informe manualmente."));
        }
    }

    private Arquivo exigirArquivo(UUID org, UUID regulamentacaoId, UUID arquivoId) {
        regulamentacoes.exigir(regulamentacaoId);
        return port.arquivo(org, regulamentacaoId, arquivoId).orElseThrow(() -> ComplianceException.notFound(
                "FILE_NOT_FOUND", "Arquivo n\u00e3o encontrado"));
    }

    private String toJson(Object o) {
        try {
            return mapper.writeValueAsString(o);
        } catch (Exception e) {
            return null;
        }
    }

    private static String str(Object o) {
        if (o == null) {
            return null;
        }
        String s = o.toString().trim();
        return s.isEmpty() || "null".equalsIgnoreCase(s) ? null : s;
    }

    private static UUID org() {
        return OrganizationContextHolder.current().organizationId().value();
    }

    private static UUID usuario() {
        return OrganizationContextHolder.current().userId();
    }
}
