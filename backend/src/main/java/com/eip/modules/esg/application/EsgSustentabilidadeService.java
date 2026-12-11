package com.eip.modules.esg.application;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.eip.modules.ai.application.AiQuotaExceededException;
import com.eip.modules.ai.domain.port.in.OcrExtractionUseCase;
import com.eip.modules.ai.domain.port.in.OcrExtractionUseCase.OcrCommand;
import com.eip.modules.ai.domain.port.in.PreencherFormularioUseCase;
import com.eip.modules.ai.domain.port.in.PreencherFormularioUseCase.Campo;
import com.eip.modules.ai.domain.port.in.PreencherFormularioUseCase.Tipo;
import com.eip.modules.document.api.StoragePort;
import com.eip.modules.esg.domain.CalculoEsg;
import com.eip.modules.esg.domain.CalculoEsg.Pegada;
import com.eip.modules.esg.domain.EsgPort;
import com.eip.modules.esg.domain.EsgPort.Certificacao;
import com.eip.modules.esg.domain.EsgPort.Gravacao;
import com.eip.modules.esg.domain.EsgPort.Opcao;
import com.eip.modules.esg.domain.EsgPort.Operacao;
import com.eip.platform.error.BusinessRuleException;
import com.eip.platform.error.CamposInvalidosException;
import com.eip.platform.error.ConcurrentModificationConflictException;
import com.eip.platform.error.ResourceNotFoundException;
import com.eip.platform.tenant.OrganizationContextHolder;
import com.eip.platform.validation.Campos;
import com.eip.platform.web.RespostaPreenchimentoIa;
import com.eip.platform.web.RespostaPreenchimentoIa.Sugestao;
import com.fasterxml.jackson.databind.ObjectMapper;

/** ESG &amp; Sustentabilidade (docs/esg-contract.md): pegada, rastreabilidade e certificacoes sobre operacoes reais. */
@Service
public class EsgSustentabilidadeService {

    public static final List<String> TIPOS = List.of("ORGANICO", "FAIR_TRADE", "RAINFOREST", "CARBON_NEUTRAL", "ISO_14001",
            "BONSUCRO", "RTRS", "UTZ", "GLOBALGAP", "OUTRA");
    /** Palavras-chave do tipo lido no certificado (OCR) para o tipo do catalogo. */
    private static final Map<String, String> PALAVRAS = new LinkedHashMap<>();

    static {
        PALAVRAS.put("organ", "ORGANICO");
        PALAVRAS.put("fair", "FAIR_TRADE");
        PALAVRAS.put("rainforest", "RAINFOREST");
        PALAVRAS.put("carbon", "CARBON_NEUTRAL");
        PALAVRAS.put("carbono", "CARBON_NEUTRAL");
        PALAVRAS.put("14001", "ISO_14001");
        PALAVRAS.put("bonsucro", "BONSUCRO");
        PALAVRAS.put("rtrs", "RTRS");
        PALAVRAS.put("responsible soy", "RTRS");
        PALAVRAS.put("utz", "UTZ");
        PALAVRAS.put("globalg", "GLOBALGAP");
    }

    private static final ZoneId FUSO = ZoneId.of("America/Sao_Paulo");
    private static final long MAX_BYTES = 15L * 1024 * 1024;

    private final EsgPort port;
    private final StoragePort storage;
    private final OcrExtractionUseCase ocr;
    private final PreencherFormularioUseCase preencher;
    private final ObjectMapper mapper;
    private final Clock clock;

    @Autowired
    public EsgSustentabilidadeService(EsgPort port, StoragePort storage, OcrExtractionUseCase ocr,
            PreencherFormularioUseCase preencher, ObjectMapper mapper) {
        this(port, storage, ocr, preencher, mapper, Clock.system(FUSO));
    }

    EsgSustentabilidadeService(EsgPort port, StoragePort storage, OcrExtractionUseCase ocr,
            PreencherFormularioUseCase preencher, ObjectMapper mapper, Clock clock) {
        this.port = port;
        this.storage = storage;
        this.ocr = ocr;
        this.preencher = preencher;
        this.mapper = mapper;
        this.clock = clock;
    }

    public record Filtro(String q, String rating, String rastreabilidade, String certificacao) {
    }

    public record OperacaoEsg(Operacao operacao, Pegada pegada, int itensRastreabilidade, String rastreabilidade,
            List<String> certificacoes, int score, String rating) {
    }

    public record Fatia(String categoria, double kg, int percentual) {
    }

    /** {@code operacoesSemMassa}: operacoes sem peso informado (fora da pegada total). */
    public record Painel(double pegadaTotalKg, Integer rastreabilidadePct, long certificacoesAtivas, Integer scoreMedio,
            String ratingMedio, long operacoes, long operacoesSemMassa, long operacoesFatorGenerico, List<Fatia> emissoes) {
    }

    public record Entrada(String tipo, String emissor, String numero, LocalDate validoDe, LocalDate validoAte,
            UUID exportId, UUID produtoId, String observacoes, Long version) {
    }

    @Transactional(readOnly = true)
    public List<OperacaoEsg> operacoes(Filtro f) {
        UUID org = org();
        LocalDate hoje = LocalDate.now(clock);
        Map<UUID, Set<UUID>> produtos = new HashMap<>();
        for (UUID[] par : port.produtosPorExportacao(org)) {
            produtos.computeIfAbsent(par[0], k -> new HashSet<>()).add(par[1]);
        }
        List<Certificacao> validas = port.certificacoes(org).stream()
                .filter(c -> !c.validoAte().isBefore(hoje) && !c.validoDe().isAfter(hoje)).toList();
        String q = Campos.norm(f == null ? null : f.q());
        List<OperacaoEsg> r = new ArrayList<>();
        for (Operacao o : port.operacoes(org)) {
            Set<UUID> prods = produtos.getOrDefault(o.exportId(), Set.of());
            List<String> certs = validas.stream()
                    .filter(c -> o.exportId().equals(c.exportId()) || (c.exportId() == null && c.produtoId() != null
                            && prods.contains(c.produtoId())))
                    .map(Certificacao::tipo).distinct().toList();
            Pegada p = CalculoEsg.pegada(o);
            int itens = CalculoEsg.itensRastreabilidade(o);
            int score = CalculoEsg.score(itens, certs.size(), p);
            OperacaoEsg op = new OperacaoEsg(o, p, itens, CalculoEsg.rastreabilidade(itens), certs, score,
                    CalculoEsg.rating(score));
            if (f != null && !Campos.vazio(f.rating()) && !f.rating().equals(op.rating())) {
                continue;
            }
            if (f != null && !Campos.vazio(f.rastreabilidade()) && !f.rastreabilidade().equals(op.rastreabilidade())) {
                continue;
            }
            if (f != null && !Campos.vazio(f.certificacao())
                    && !("NENHUMA".equals(f.certificacao()) ? certs.isEmpty() : certs.contains(f.certificacao()))) {
                continue;
            }
            if (!q.isEmpty() && !(Campos.norm(o.referencia()).contains(q) || Campos.norm(o.produtoNome()).contains(q)
                    || Campos.norm(o.destinoNome()).contains(q) || Campos.norm(o.clienteNome()).contains(q))) {
                continue;
            }
            r.add(op);
        }
        return r;
    }

    @Transactional(readOnly = true)
    public Painel painel(Filtro f) {
        List<OperacaoEsg> l = operacoes(f);
        LocalDate hoje = LocalDate.now(clock);
        double prod = 0;
        double transp = 0;
        long semMassa = 0;
        long generico = 0;
        long completas = 0;
        long soma = 0;
        for (OperacaoEsg o : l) {
            soma += o.score();
            completas += "COMPLETA".equals(o.rastreabilidade()) ? 1 : 0;
            if (o.pegada().totalKg() == null) {
                semMassa++;
                continue;
            }
            generico += o.pegada().fatorGenerico() ? 1 : 0;
            prod += o.pegada().producaoKg();
            transp += o.pegada().transporteKg();
        }
        double total = prod + transp;
        List<Fatia> fatias = total <= 0 ? List.of() : List.of(
                new Fatia("PRODUCAO", Math.round(prod), (int) Math.round(100 * prod / total)),
                new Fatia("TRANSPORTE", Math.round(transp), 100 - (int) Math.round(100 * prod / total)));
        long ativas = port.certificacoes(org()).stream()
                .filter(c -> !c.validoAte().isBefore(hoje) && !c.validoDe().isAfter(hoje)).count();
        Integer media = l.isEmpty() ? null : Math.round((float) soma / l.size());
        return new Painel(Math.round(total), l.isEmpty() ? null : Math.round(100f * completas / l.size()), ativas, media,
                media == null ? null : CalculoEsg.rating(media), l.size(), semMassa, generico, fatias);
    }

    // ------------------------------------------------------------ certificacoes

    @Transactional(readOnly = true)
    public List<Certificacao> certificacoes() {
        return port.certificacoes(org());
    }

    @Transactional(readOnly = true)
    public Map<String, List<Opcao>> opcoes() {
        return Map.of("exportacoes", port.exportacoes(org()), "produtos", port.produtos(org()));
    }

    @Transactional
    public Certificacao criar(Entrada in) {
        UUID id = UUID.randomUUID();
        port.inserir(org(), id, validar(in, null), usuario());
        return exigir(id);
    }

    @Transactional
    public Certificacao atualizar(UUID id, Entrada in) {
        exigir(id);
        if (in == null || in.version() == null) {
            throw new CamposInvalidosException(Map.of("version", "Campo obrigat\u00f3rio"));
        }
        if (!port.atualizar(org(), id, validar(in, id), in.version())) {
            throw new ConcurrentModificationConflictException("Certifica\u00e7\u00e3o alterada por outro usu\u00e1rio.");
        }
        return exigir(id);
    }

    @Transactional
    public void remover(UUID id) {
        if (!port.remover(org(), id)) {
            throw new ResourceNotFoundException("ESG_CERT_NOT_FOUND", "Certifica\u00e7\u00e3o n\u00e3o encontrada");
        }
    }

    private Gravacao validar(Entrada in, UUID excetoId) {
        if (in == null) {
            throw new BusinessRuleException("VALIDATION_ERROR", "Corpo ausente");
        }
        UUID org = org();
        Map<String, String> erros = new LinkedHashMap<>();
        if (in.tipo() == null || !TIPOS.contains(in.tipo())) {
            erros.put("tipo", "Selecione o tipo de certifica\u00e7\u00e3o");
        }
        String emissor = Campos.texto(in.emissor(), 200);
        if (emissor == null || emissor.length() < 2) {
            erros.put("emissor", "Informe o emissor");
        }
        String numero = Campos.texto(in.numero(), 80);
        if (numero == null || !numero.matches("[A-Za-z0-9][A-Za-z0-9 ./_-]{1,79}")) {
            erros.put("numero", "N\u00famero inv\u00e1lido");
        }
        if (in.validoDe() == null) {
            erros.put("validoDe", "Informe o in\u00edcio da validade");
        }
        if (in.validoAte() == null) {
            erros.put("validoAte", "Informe o fim da validade");
        } else if (in.validoDe() != null && in.validoAte().isBefore(in.validoDe())) {
            erros.put("validoAte", "Deve ser igual ou posterior ao in\u00edcio");
        } else if (in.validoDe() != null && in.validoAte().isAfter(in.validoDe().plusYears(10))) {
            erros.put("validoAte", "Validade acima de 10 anos");
        }
        if (in.exportId() != null && !port.exportacaoExiste(org, in.exportId())) {
            erros.put("exportId", "Exporta\u00e7\u00e3o n\u00e3o encontrada");
        }
        if (in.produtoId() != null && !port.produtoExiste(org, in.produtoId())) {
            erros.put("produtoId", "Produto n\u00e3o encontrado");
        }
        if (in.exportId() == null && in.produtoId() == null) {
            erros.put("produtoId", "Vincule a uma exporta\u00e7\u00e3o ou a um produto");
        }
        if (erros.isEmpty() && port.numeroExiste(org, in.tipo(), numero, excetoId)) {
            erros.put("numero", "J\u00e1 existe certifica\u00e7\u00e3o deste tipo com este n\u00famero");
        }
        if (!erros.isEmpty()) {
            throw new CamposInvalidosException(erros);
        }
        return new Gravacao(in.tipo(), emissor, numero, in.validoDe(), in.validoAte(), in.exportId(), in.produtoId(),
                Campos.texto(in.observacoes(), 2000), null);
    }

    // ------------------------------------------------------------ Preencher com IA

    /** Certificado escaneado (OCR Gemini, docKind CERTIFICADO_EXPORTACAO): numero, emissor, validade, produto. */
    public RespostaPreenchimentoIa preencherPorDocumento(String nomeArquivo, byte[] bytes) {
        UUID org = org();
        if (bytes == null || bytes.length == 0) {
            throw new CamposInvalidosException(Map.of("file", "Arquivo ausente ou vazio"));
        }
        if (bytes.length > MAX_BYTES) {
            throw new CamposInvalidosException(Map.of("file", "O arquivo excede 15 MB"));
        }
        String mime = Campos.mimeDocumento(bytes);
        if (mime == null) {
            throw new CamposInvalidosException(Map.of("file", "Envie PDF, PNG ou JPEG"));
        }
        String nome = nomeArquivo == null ? "certificado" : nomeArquivo.replaceAll("[\\\\/\\p{Cntrl}]", "_");
        String key = storage.buildKey(org, UUID.randomUUID(), nome.length() > 120 ? nome.substring(0, 120) : nome);
        String uri = storage.upload(key, bytes, mime);
        OcrExtractionUseCase.OcrExtractionView r;
        try {
            r = ocr.extract(new OcrCommand(uri != null ? uri : key, mime, "CERTIFICADO_EXPORTACAO"));
        } catch (AiQuotaExceededException e) {
            return RespostaPreenchimentoIa.falha("SEM_FRANQUIA", "Franquia de OCR esgotada. Preencha manualmente.");
        } catch (RuntimeException e) {
            return RespostaPreenchimentoIa.falha("FALHA", "N\u00e3o foi poss\u00edvel ler o documento. Preencha manualmente.");
        }
        @SuppressWarnings("unchecked")
        Map<String, Object> ex = r.extraction() == null ? Map.of() : mapper.convertValue(r.extraction(), Map.class);
        List<Sugestao> s = new ArrayList<>();
        String tipoLido = str(ex.get("certificateType"));
        if (tipoLido != null) {
            String t = tipo(tipoLido);
            s.add(new Sugestao("tipo", tipoLido, t, t == null ? "Tipo n\u00e3o \u00e9 uma certifica\u00e7\u00e3o ESG do cat\u00e1logo." : null));
        }
        sug(s, "emissor", ex.get("issuingAuthority"));
        sug(s, "numero", ex.get("certificateNumber"));
        data(s, "validoDe", str(ex.get("issueDate")));
        data(s, "validoAte", str(ex.get("expiryDate")));
        String prod = str(ex.get("productName"));
        if (prod != null) {
            String id = casar(port.produtos(org), prod);
            s.add(new Sugestao("produtoId", prod, id, id == null ? "Produto n\u00e3o encontrado no cadastro." : null));
        }
        return new RespostaPreenchimentoIa("CONCLUIDO", r.completenessScore(), true,
                r.discrepancies() == null ? List.of() : r.discrepancies(), List.copyOf(s));
    }

    @Transactional(readOnly = true)
    public RespostaPreenchimentoIa preencherPorTexto(String texto) {
        UUID org = org();
        List<Opcao> exps = port.exportacoes(org);
        List<Opcao> prods = port.produtos(org);
        var r = preencher.preencher(new PreencherFormularioUseCase.Pedido("Registrar Certifica\u00e7\u00e3o ESG", List.of(
                new Campo("tipo", "Tipo de certifica\u00e7\u00e3o", Tipo.OPCAO, TIPOS),
                Campo.de("emissor", "Emissor / certificadora", Tipo.TEXTO),
                Campo.de("numero", "N\u00famero do certificado", Tipo.TEXTO),
                Campo.de("validoDe", "V\u00e1lido de", Tipo.DATA), Campo.de("validoAte", "V\u00e1lido at\u00e9", Tipo.DATA),
                new Campo("exportacao", "Refer\u00eancia da exporta\u00e7\u00e3o", Tipo.OPCAO,
                        exps.stream().map(Opcao::nome).toList()),
                new Campo("produto", "Produto", Tipo.OPCAO, prods.stream().map(Opcao::nome).filter(n -> n != null).toList())),
                texto));
        List<Sugestao> s = new ArrayList<>();
        r.valores().forEach((k, v) -> {
            switch (k) {
                case "exportacao" -> s.add(new Sugestao("exportId", v, exps.stream().filter(o -> v.equals(o.nome()))
                        .map(o -> o.id().toString()).findFirst().orElse(null), null));
                case "produto" -> s.add(new Sugestao("produtoId", v, casar(prods, v), null));
                default -> s.add(new Sugestao(k, v, v, null));
            }
        });
        return new RespostaPreenchimentoIa("CONCLUIDO", Math.min(100, s.size() * 100 / 6), true, r.avisos(), s);
    }

    static String tipo(String lido) {
        String n = Campos.norm(lido);
        for (Map.Entry<String, String> e : PALAVRAS.entrySet()) {
            if (n.contains(e.getKey())) {
                return e.getValue();
            }
        }
        return null;
    }

    private static String casar(List<Opcao> l, String nome) {
        String n = Campos.norm(nome);
        return l.stream().filter(o -> o.nome() != null && (Campos.norm(o.nome()).equals(n)
                || (Campos.norm(o.nome()).length() >= 3 && n.contains(Campos.norm(o.nome())))))
                .map(o -> o.id().toString()).findFirst().orElse(null);
    }

    private static void data(List<Sugestao> s, String campo, String lido) {
        if (lido == null) {
            return;
        }
        String v = null;
        for (String p : List.of("yyyy-MM-dd", "dd/MM/yyyy", "dd.MM.yyyy", "dd-MM-yyyy")) {
            try {
                v = LocalDate.parse(lido.length() > 10 ? lido.substring(0, 10) : lido,
                        DateTimeFormatter.ofPattern(p, Locale.ROOT)).toString();
                break;
            } catch (DateTimeParseException e) {
                // proximo formato
            }
        }
        s.add(new Sugestao(campo, lido, v, v == null ? "Data ileg\u00edvel" : null));
    }

    private static void sug(List<Sugestao> s, String campo, Object v) {
        String t = str(v);
        if (t != null) {
            s.add(new Sugestao(campo, t, t.length() > 200 ? t.substring(0, 200) : t, null));
        }
    }

    private static String str(Object v) {
        return v == null || String.valueOf(v).isBlank() || "null".equals(String.valueOf(v)) ? null : String.valueOf(v).trim();
    }

    private Certificacao exigir(UUID id) {
        return port.certificacao(org(), id).orElseThrow(() -> new ResourceNotFoundException("ESG_CERT_NOT_FOUND",
                "Certifica\u00e7\u00e3o n\u00e3o encontrada"));
    }

    private static UUID org() {
        return OrganizationContextHolder.current().organizationId().value();
    }

    private static UUID usuario() {
        return OrganizationContextHolder.current().userId();
    }
}
