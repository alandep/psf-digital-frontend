package com.eip.modules.compliance.application;

import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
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
import com.eip.modules.compliance.application.LicencaApplicationService.Detalhe;
import com.eip.modules.compliance.domain.model.ComplianceException;
import com.eip.modules.compliance.domain.port.out.LicencaDocumentoPort;
import com.eip.modules.compliance.domain.port.out.LicencaDocumentoPort.Documento;
import com.eip.modules.compliance.domain.port.out.LicencaGestaoPort;
import com.eip.modules.compliance.domain.port.out.LicencaGestaoPort.Gravacao;
import com.eip.modules.compliance.domain.port.out.LicencaGestaoPort.Linha;
import com.eip.modules.compliance.domain.port.out.LicencaGestaoPort.TipoOpcao;
import com.eip.modules.compliance.domain.port.out.TimelineLicencaRepositoryPort;
import com.eip.modules.document.api.StoragePort;
import com.eip.modules.reference.api.OrgaoReguladorPort;
import com.eip.modules.reference.api.OrgaoReguladorPort.Orgao;
import com.eip.platform.tenant.OrganizationContextHolder;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import lombok.RequiredArgsConstructor;

/**
 * Anexos, OCR e resumo de IA da licenca (requisitos 12.10 e 22.x). O binario vai para o Servico_Armazenamento (PDF,
 * PNG ou JPEG de ate 15 MB; 422 no campo {@code file} com a causa) e o download usa URL assinada. O OCR usa o
 * {@code docKind} {@code LICENCA_REGULATORIA} do modulo ai (medido na franquia); as sugestoes ficam gravadas no anexo e
 * so alteram a licenca por acao explicita do usuario. Falha de OCR ou franquia esgotada mantem o arquivo. Chamadas
 * externas (storage, OCR, IA) ficam fora das transacoes de banco.
 */
@Service
@RequiredArgsConstructor
public class LicencaArquivoService {

    public static final String DOC_KIND = "LICENCA_REGULATORIA";

    private final LicencaDocumentoPort documentos;
    private final LicencaGestaoPort gestao;
    private final OrgaoReguladorPort orgaos;
    private final TimelineLicencaRepositoryPort timeline;
    private final LicencaApplicationService licencas;
    private final StoragePort storage;
    private final OcrExtractionUseCase ocr;
    private final ComplianceAiService ia;
    private final ObjectMapper mapper;
    private final TransactionOperations tx;

    /** Sugestao de OCR; {@code valor} e o valor a gravar (id, texto ou data ISO). */
    public record Sugestao(String campo, String valorAtual, String valorSugerido, double confianca, String valor) {
    }

    /** Resultado do OCR; {@code ocrStatus} = CONCLUIDO, FALHA ou SEM_FRANQUIA. */
    public record OcrView(UUID documentoId, String ocrStatus, int score, boolean needsReview,
            List<String> discrepancias, List<Sugestao> sugestoes) {
    }

    public record Download(String url, java.time.OffsetDateTime expiresAt) {
    }

    // ------------------------------------------------------------------ anexos

    public Documento anexar(UUID licencaId, String nomeArquivo, byte[] bytes) {
        UUID org = org();
        UUID usuario = usuario();
        String mime = LicencaArquivoValidator.validar(bytes);
        tx.executeWithoutResult(s -> exigirLicenca(org, licencaId));
        UUID id = UUID.randomUUID();
        String nome = LicencaArquivoValidator.nomeSeguro(nomeArquivo);
        String key = storage.buildKey(org, id, nome);
        String uri = storage.upload(key, bytes, mime);
        Documento d = new Documento(id, licencaId, key, uri, nome, mime, bytes.length,
                LicencaDocumentoPort.OCR_NAO_EXECUTADO, null, usuario, Instant.now());
        tx.executeWithoutResult(s -> {
            documentos.inserir(org, d);
            timeline.registrar(org, licencaId, usuario, "Documento anexado",
                    TimelineLicencaRepositoryPort.ORIGEM_EIP, Map.of("documentoId", id.toString(), "arquivo", nome));
        });
        return d;
    }

    public List<Documento> listar(UUID licencaId) {
        UUID org = org();
        return tx.execute(s -> {
            exigirLicenca(org, licencaId);
            return documentos.listar(org, licencaId);
        });
    }

    /** URL assinada de download. */
    public Download download(UUID licencaId, UUID docId) {
        UUID org = org();
        Documento d = tx.execute(s -> exigirDocumento(org, licencaId, docId));
        StoragePort.SignedUrl url = storage.signedDownload(d.storageKey());
        return new Download(url.url(), url.expiresAt());
    }

    // ------------------------------------------------------------------ OCR

    public OcrView extrair(UUID licencaId, UUID docId) {
        UUID org = org();
        UUID usuario = usuario();
        record Ctx(Linha licenca, Documento doc) {
        }
        Ctx ctx = tx.execute(s -> new Ctx(exigirLicenca(org, licencaId), exigirDocumento(org, licencaId, docId)));
        Documento d = ctx.doc();
        OcrExtractionView r;
        try {
            r = ocr.extract(new OcrCommand(d.storageUri() != null ? d.storageUri() : d.storageKey(),
                    d.contentType(), DOC_KIND));
        } catch (AiQuotaExceededException e) {
            return falha(org, d, LicencaDocumentoPort.OCR_SEM_FRANQUIA,
                    "Franquia de OCR esgotada. O arquivo foi mantido; tente novamente ap\u00f3s a renova\u00e7\u00e3o.");
        } catch (RuntimeException e) {
            String causa = e.getMessage() == null || e.getMessage().isBlank() ? e.getClass().getSimpleName()
                    : e.getMessage();
            return falha(org, d, LicencaDocumentoPort.OCR_FALHA, "Falha ao extrair o documento por OCR: " + causa
                    + " O arquivo foi mantido; tente novamente mais tarde.");
        }
        @SuppressWarnings("unchecked")
        Map<String, Object> ex = r.extraction() == null ? Map.of() : mapper.convertValue(r.extraction(), Map.class);
        List<String> discrepancias = new ArrayList<>(r.discrepancies() == null ? List.of() : r.discrepancies());
        return tx.execute(s -> {
            List<Sugestao> sugestoes = sugerir(org, ex, ctx.licenca(), r.completenessScore() / 100.0, discrepancias);
            OcrView v = new OcrView(docId, LicencaDocumentoPort.OCR_CONCLUIDO, r.completenessScore(),
                    r.needsReview(), List.copyOf(discrepancias), List.copyOf(sugestoes));
            documentos.atualizarOcr(org, docId, LicencaDocumentoPort.OCR_CONCLUIDO, toJson(v));
            timeline.registrar(org, licencaId, usuario, "OCR executado", TimelineLicencaRepositoryPort.ORIGEM_EIP,
                    Map.of("documentoId", docId.toString(), "sugestoes", sugestoes.size(),
                            "discrepancias", discrepancias.size()));
            return v;
        });
    }

    private OcrView falha(UUID org, Documento d, String status, String mensagem) {
        tx.executeWithoutResult(s -> documentos.atualizarOcr(org, d.id(), status, null));
        return new OcrView(d.id(), status, 0, true, List.of(mensagem), List.of());
    }

    /** Aplica a licenca somente os campos aceitos pelo usuario, tomados das sugestoes gravadas no anexo. */
    public Detalhe aplicarSugestao(UUID licencaId, UUID docId, List<String> campos) {
        UUID org = org();
        if (campos == null || campos.isEmpty()) {
            throw ComplianceException.unprocessable("VALIDATION_ERROR", "campos",
                    "Informe ao menos um campo para aplicar.");
        }
        tx.executeWithoutResult(s -> aplicar(org, usuario(), licencaId, docId, campos));
        return licencas.detalhe(licencaId);
    }

    private void aplicar(UUID org, UUID usuario, UUID licencaId, UUID docId, List<String> campos) {
        Linha l = exigirLicenca(org, licencaId);
        Documento d = exigirDocumento(org, licencaId, docId);
        JsonNode root = parse(d.ocrSugestoes());
        JsonNode pendentes = root == null ? null : root.path("sugestoes");
        if (pendentes == null || !pendentes.isArray() || pendentes.isEmpty()) {
            throw ComplianceException.unprocessable("OCR_NO_SUGGESTIONS", "campos",
                    "N\u00e3o h\u00e1 sugest\u00f5es pendentes do OCR neste arquivo.");
        }
        Map<String, JsonNode> porCampo = new LinkedHashMap<>();
        pendentes.forEach(n -> porCampo.put(n.path("campo").asText(), n));
        Map<String, String> valores = new LinkedHashMap<>();
        for (String campo : campos) {
            JsonNode n = porCampo.get(campo);
            if (n == null) {
                throw ComplianceException.unprocessable("VALIDATION_ERROR", "campos",
                        "Sem sugest\u00e3o pendente para o campo: " + campo);
            }
            valores.put(campo, n.path("valor").asText(null));
        }
        Gravacao g = aplicarCampos(org, l, valores);
        if (g.validade() != null && g.emissao() != null && g.validade().isBefore(g.emissao())) {
            throw ComplianceException.unprocessable("VALIDATION_ERROR", "expiryDate",
                    "Validade deve ser maior ou igual \u00e0 emiss\u00e3o");
        }
        if (g.numeroOficial() != null && gestao.numeroOficialExiste(org, g.orgaoId(), g.numeroOficial(), l.id())) {
            throw ComplianceException.conflict("DUPLICATE_OFFICIAL_NUMBER",
                    "J\u00e1 existe licen\u00e7a com este n\u00famero oficial para o \u00f3rg\u00e3o.");
        }
        if (!gestao.atualizar(org, l.id(), g, l.version(), usuario)) {
            throw ComplianceException.conflict("CONCURRENT_MODIFICATION", LicencaApplicationService.MSG_VERSAO);
        }
        ObjectNode obj = (ObjectNode) root;
        ArrayNode restantes = mapper.createArrayNode();
        pendentes.forEach(n -> {
            if (!campos.contains(n.path("campo").asText())) {
                restantes.add(n);
            }
        });
        obj.set("sugestoes", restantes);
        ArrayNode aplicadas = obj.path("aplicadas").isArray() ? (ArrayNode) obj.get("aplicadas")
                : mapper.createArrayNode();
        campos.forEach(aplicadas::add);
        obj.set("aplicadas", aplicadas);
        documentos.atualizarOcr(org, docId, d.ocrStatus(), obj.toString());
        timeline.registrar(org, licencaId, usuario, "Sugest\u00e3o de OCR aplicada",
                TimelineLicencaRepositoryPort.ORIGEM_EIP, Map.of("documentoId", docId.toString(),
                        "campos", String.join(",", campos)));
    }

    private Gravacao aplicarCampos(UUID org, Linha l, Map<String, String> v) {
        String oficial = v.getOrDefault("officialNumber", l.numeroOficial());
        UUID orgaoId = l.orgaoId();
        String sigla = l.orgaoSigla();
        if (v.containsKey("regulatoryBodyId")) {
            orgaoId = UUID.fromString(v.get("regulatoryBodyId"));
            Orgao o = orgaos.porId(org, orgaoId).orElseThrow(() -> ComplianceException.unprocessable(
                    "VALIDATION_ERROR", "regulatoryBodyId", "Registro n\u00e3o encontrado"));
            sigla = o.sigla();
        }
        UUID produto = l.productId();
        String codigo = l.codigoProduto();
        if (v.containsKey("productId")) {
            produto = UUID.fromString(v.get("productId"));
            if (!gestao.existe(org, TipoOpcao.PRODUTO, produto)) {
                throw ComplianceException.unprocessable("VALIDATION_ERROR", "productId",
                        "Registro n\u00e3o encontrado");
            }
            codigo = gestao.produto(org, produto).map(p -> p.ncm()).orElse(codigo);
        }
        String pais = v.getOrDefault("destinationCountryCode", l.paisDestino());
        LocalDate emissao = v.containsKey("issueDate") ? LocalDate.parse(v.get("issueDate")) : l.emissao();
        LocalDate validade = v.containsKey("expiryDate") ? LocalDate.parse(v.get("expiryDate")) : l.validade();
        return new Gravacao(l.numero(), l.numero(), oficial, l.tipo(), l.status(), l.empresaId(), produto, codigo,
                pais, orgaoId, sigla, l.responsavelId(), l.exportId(), l.contratoId(), l.observacoes(), emissao,
                validade);
    }

    // ------------------------------------------------------------------ sugestoes

    /**
     * Sugestoes a partir do texto lido: numero oficial, orgao, produto, pais, emissao e validade. Nome sem
     * correspondencia unica no cadastro e data invalida ou ausente viram discrepancia e nao geram sugestao.
     */
    List<Sugestao> sugerir(UUID org, Map<String, Object> ex, Linha l, double confianca, List<String> discrepancias) {
        List<Sugestao> out = new ArrayList<>();
        String oficial = texto(ex, "officialNumber");
        if (oficial != null) {
            if (l.numeroOficial() != null && !l.numeroOficial().equalsIgnoreCase(oficial)) {
                discrepancias.add("N\u00famero oficial lido \"" + oficial + "\" difere do cadastrado \""
                        + l.numeroOficial() + "\".");
            }
            if (!oficial.equalsIgnoreCase(l.numeroOficial())) {
                out.add(new Sugestao("officialNumber", l.numeroOficial(), oficial, confianca, oficial));
            }
        }
        String orgaoLido = texto(ex, "regulatoryBody");
        if (orgaoLido != null) {
            List<Orgao> achados = orgaos.listar(org).stream()
                    .filter(o -> LicencaFiltroMotor.normalizar(o.sigla()).equals(LicencaFiltroMotor.normalizar(orgaoLido))
                            || LicencaFiltroMotor.normalizar(o.nome()).equals(LicencaFiltroMotor.normalizar(orgaoLido)))
                    .toList();
            if (achados.size() != 1) {
                discrepancias.add(naoUnico("\u00d3rg\u00e3o", orgaoLido, achados.size()));
            } else if (!achados.get(0).id().equals(l.orgaoId())) {
                out.add(new Sugestao("regulatoryBodyId", l.orgaoSigla(), achados.get(0).sigla(), confianca,
                        achados.get(0).id().toString()));
            }
        }
        String produtoLido = texto(ex, "productName");
        if (produtoLido != null) {
            var achados = gestao.opcoes(org, TipoOpcao.PRODUTO).stream()
                    .filter(o -> LicencaFiltroMotor.normalizar(o.nome()).equals(LicencaFiltroMotor.normalizar(produtoLido)))
                    .toList();
            if (achados.size() != 1) {
                discrepancias.add(naoUnico("Produto", produtoLido, achados.size()));
            } else if (!achados.get(0).id().equals(l.productId())) {
                out.add(new Sugestao("productId", l.produtoNome(), achados.get(0).nome(), confianca,
                        achados.get(0).id().toString()));
            }
        }
        String paisLido = texto(ex, "destinationCountry");
        if (paisLido != null) {
            if (paisLido.matches("[A-Za-z]{2}")) {
                String codigo = paisLido.toUpperCase(java.util.Locale.ROOT);
                if (!codigo.equalsIgnoreCase(l.paisDestino())) {
                    out.add(new Sugestao("destinationCountryCode", l.paisDestino(), codigo, confianca, codigo));
                }
            } else {
                discrepancias.add("Pa\u00eds \"" + paisLido + "\" sem c\u00f3digo ISO de duas letras; o campo n\u00e3o foi preenchido.");
            }
        }
        data(out, discrepancias, "issueDate", "Emiss\u00e3o", texto(ex, "issueDate"), l.emissao(), confianca);
        data(out, discrepancias, "expiryDate", "Validade", texto(ex, "expiryDate"), l.validade(), confianca);
        return out;
    }

    private static void data(List<Sugestao> out, List<String> discrepancias, String campo, String rotulo,
            String lido, LocalDate atual, double confianca) {
        if (lido == null) {
            return;
        }
        try {
            LocalDate d = LocalDate.parse(lido);
            if (atual != null && !atual.equals(d)) {
                discrepancias.add(rotulo + " lida (" + d + ") difere da cadastrada (" + atual + ").");
            }
            if (!d.equals(atual)) {
                out.add(new Sugestao(campo, atual == null ? null : atual.toString(), d.toString(), confianca,
                        d.toString()));
            }
        } catch (DateTimeParseException e) {
            discrepancias.add(rotulo + " lida (\"" + lido + "\") em formato inv\u00e1lido; o campo n\u00e3o foi preenchido.");
        }
    }

    private static String naoUnico(String rotulo, String lido, int n) {
        return rotulo + " \"" + lido + "\" " + (n == 0 ? "sem correspond\u00eancia no cadastro"
                : "com mais de uma correspond\u00eancia no cadastro") + "; o campo n\u00e3o foi preenchido.";
    }

    // ------------------------------------------------------------------ IA

    /** Resumo de IA (Gerado por IA) sobre os indicadores ja calculados da licenca. */
    public Insight resumoIa(UUID licencaId) {
        UUID org = org();
        Detalhe d = licencas.detalhe(licencaId);
        Linha l = d.item().linha();
        Map<String, Object> ind = new LinkedHashMap<>();
        put(ind, "numero", l.numero());
        put(ind, "tipo", l.tipo());
        put(ind, "statusEfetivo", d.item().efetivo().name());
        put(ind, "validade", l.validade() == null ? null : l.validade().toString());
        put(ind, "diasParaVencer", d.item().diasParaVencer());
        put(ind, "score", d.item().score());
        put(ind, "risco", d.item().risco() == null ? null : d.item().risco().name());
        put(ind, "orgao", l.orgaoSigla());
        put(ind, "pais", l.paisDestino());
        put(ind, "produto", l.produtoNome());
        List<Map<String, Object>> vs = new ArrayList<>();
        d.verificacoes().forEach(v -> vs.add(Map.of("tipo", v.tipo().name(), "status", v.status().name(),
                "aplicavel", v.aplicavel())));
        ind.put("verificacoes", vs);
        return ia.generate(org, ComplianceInsightKind.LICENCA, licencaId, ind);
    }

    private static void put(Map<String, Object> m, String k, Object v) {
        if (v != null) {
            m.put(k, v);
        }
    }

    // ------------------------------------------------------------------ utilitarios

    private String toJson(OcrView v) {
        ObjectNode n = mapper.createObjectNode();
        n.put("score", v.score());
        n.put("needsReview", v.needsReview());
        n.set("discrepancias", mapper.valueToTree(v.discrepancias()));
        n.set("sugestoes", mapper.valueToTree(v.sugestoes()));
        n.set("aplicadas", mapper.createArrayNode());
        return n.toString();
    }

    private JsonNode parse(String json) {
        try {
            return json == null ? null : mapper.readTree(json);
        } catch (Exception e) {
            return null;
        }
    }

    private static String texto(Map<String, Object> ex, String chave) {
        Object v = ex.get(chave);
        if (v == null) {
            return null;
        }
        String s = v.toString().trim();
        return s.isEmpty() ? null : s;
    }

    private Linha exigirLicenca(UUID org, UUID id) {
        return gestao.porId(org, id).orElseThrow(
                () -> ComplianceException.notFound("NOT_FOUND", "Licen\u00e7a n\u00e3o encontrada: " + id));
    }

    private Documento exigirDocumento(UUID org, UUID licencaId, UUID docId) {
        exigirLicenca(org, licencaId);
        return documentos.buscar(org, licencaId, docId).orElseThrow(
                () -> ComplianceException.notFound("NOT_FOUND", "Documento n\u00e3o encontrado: " + docId));
    }

    private static UUID org() {
        return OrganizationContextHolder.current().organizationId().value();
    }

    private static UUID usuario() {
        return OrganizationContextHolder.current().userId();
    }
}
