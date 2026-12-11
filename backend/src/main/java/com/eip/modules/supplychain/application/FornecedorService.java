package com.eip.modules.supplychain.application;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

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
import com.eip.modules.supplychain.domain.FornecedorPort;
import com.eip.modules.supplychain.domain.FornecedorPort.Avaliacao;
import com.eip.modules.supplychain.domain.FornecedorPort.Gravacao;
import com.eip.modules.supplychain.domain.FornecedorPort.Indicadores;
import com.eip.modules.supplychain.domain.FornecedorPort.Linha;
import com.eip.platform.error.BusinessRuleException;
import com.eip.platform.error.CamposInvalidosException;
import com.eip.platform.error.ConcurrentModificationConflictException;
import com.eip.platform.error.ResourceNotFoundException;
import com.eip.platform.tenant.OrganizationContextHolder;
import com.eip.platform.validation.Campos;
import com.eip.platform.web.RespostaPreenchimentoIa;
import com.eip.platform.web.RespostaPreenchimentoIa.Sugestao;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Gestao de Fornecedores (docs/fornecedores-contract.md): cadastro, qualificacao, auditorias e desempenho de entrega.
 * O score de risco e calculado de dados gravados (auditoria, entregas e screening de compliance), nunca digitado.
 */
@Service
public class FornecedorService {

    public static final List<String> CATEGORIAS = List.of("MATERIA_PRIMA", "EMBALAGEM", "LOGISTICA", "EQUIPAMENTOS",
            "SERVICOS", "INSUMOS_AGRICOLAS", "OUTRO");
    public static final List<String> STATUS = List.of("PENDENTE", "QUALIFICADO", "CONDICIONAL", "REPROVADO", "BLOQUEADO");
    public static final int ALTO_RISCO = 60;
    private static final ZoneId FUSO = ZoneId.of("America/Sao_Paulo");
    private static final long MAX_BYTES = 15L * 1024 * 1024;

    private final FornecedorPort port;
    private final StoragePort storage;
    private final OcrExtractionUseCase ocr;
    private final PreencherFormularioUseCase preencher;
    private final ObjectMapper mapper;
    private final Clock clock;

    @Autowired
    public FornecedorService(FornecedorPort port, StoragePort storage, OcrExtractionUseCase ocr,
            PreencherFormularioUseCase preencher, ObjectMapper mapper) {
        this(port, storage, ocr, preencher, mapper, Clock.system(FUSO));
    }

    FornecedorService(FornecedorPort port, StoragePort storage, OcrExtractionUseCase ocr,
            PreencherFormularioUseCase preencher, ObjectMapper mapper, Clock clock) {
        this.port = port;
        this.storage = storage;
        this.ocr = ocr;
        this.preencher = preencher;
        this.mapper = mapper;
        this.clock = clock;
    }

    public record Filtro(String q, String categoria, String status, String pais) {
    }

    /** {@code performanceEntrega} % no prazo (12 meses); nulo sem entregas registradas. */
    public record Item(Linha fornecedor, Indicadores indicadores, int scoreRisco, Integer performanceEntrega,
            boolean auditoriaVencida) {
    }

    public record Kpis(long total, long qualificados, long pendentes, long altoRisco, Integer scoreMedioRisco,
            Integer performanceEntrega) {
    }

    public record Entrada(String razaoSocial, String nomeFantasia, String documento, String pais, String cidade,
            String categoria, String status, String contatoNome, String email, String telefone, String website,
            Integer contratosAtivos, String observacoes, Long version) {
    }

    public record NovaAvaliacao(LocalDate dataAuditoria, Integer nota, Integer entregasTotal, Integer entregasNoPrazo,
            String observacoes) {
    }

    public record Detalhe(Item item, List<Avaliacao> avaliacoes) {
    }

    @Transactional(readOnly = true)
    public List<Item> listar(Filtro f) {
        UUID org = org();
        LocalDate hoje = LocalDate.now(clock);
        Map<UUID, Indicadores> ind = port.indicadores(org, hoje.minusMonths(12)).stream()
                .collect(Collectors.toMap(Indicadores::fornecedorId, Function.identity()));
        String q = Campos.norm(f == null ? null : f.q());
        String qd = q.replaceAll("[^a-z0-9]", "");
        return port.listar(org).stream()
                .filter(l -> f == null || Campos.vazio(f.categoria()) || f.categoria().equals(l.categoria()))
                .filter(l -> f == null || Campos.vazio(f.status()) || f.status().equals(l.status()))
                .filter(l -> f == null || Campos.vazio(f.pais()) || f.pais().equalsIgnoreCase(l.paisCodigo()))
                .filter(l -> q.isEmpty() || Campos.norm(l.razaoSocial()).contains(q) || Campos.norm(l.nomeFantasia()).contains(q)
                        || Campos.norm(l.contatoNome()).contains(q) || Campos.norm(l.cidade()).contains(q)
                        || (!qd.isEmpty() && Campos.chaveDocumento(l.documento()).toLowerCase().contains(qd)))
                .map(l -> item(l, ind.get(l.id()), hoje)).toList();
    }

    @Transactional(readOnly = true)
    public Kpis kpis(Filtro f) {
        List<Item> l = listar(f);
        long entregas = 0;
        long noPrazo = 0;
        long soma = 0;
        for (Item i : l) {
            soma += i.scoreRisco();
            if (i.indicadores() != null) {
                entregas += i.indicadores().entregasTotal();
                noPrazo += i.indicadores().entregasNoPrazo();
            }
        }
        return new Kpis(l.size(), l.stream().filter(i -> "QUALIFICADO".equals(i.fornecedor().status())).count(),
                l.stream().filter(i -> "PENDENTE".equals(i.fornecedor().status())).count(),
                l.stream().filter(i -> i.scoreRisco() >= ALTO_RISCO).count(),
                l.isEmpty() ? null : Math.round((float) soma / l.size()),
                entregas == 0 ? null : Math.round(100f * noPrazo / entregas));
    }

    @Transactional(readOnly = true)
    public Detalhe detalhe(UUID id) {
        UUID org = org();
        Linha l = exigir(id);
        LocalDate hoje = LocalDate.now(clock);
        Indicadores ind = port.indicadores(org, hoje.minusMonths(12)).stream().filter(i -> i.fornecedorId().equals(id))
                .findFirst().orElse(null);
        return new Detalhe(item(l, ind, hoje), port.avaliacoes(org, id));
    }

    /**
     * Score 0..100 (maior = mais risco): auditoria (sem auditoria 25; senao 40% de (100 - nota)), auditoria com mais de
     * 12 meses +10, entregas (sem registro 10; senao 30% do atraso), screening (MEDIO 10, ALTO 25, CRITICO 40).
     * REPROVADO ou BLOQUEADO nunca fica abaixo de 80.
     */
    static int score(String status, Indicadores ind, LocalDate hoje) {
        double s;
        if (ind == null || ind.ultimaNota() == null) {
            s = 25;
        } else {
            s = 0.4 * (100 - ind.ultimaNota());
            if (ind.ultimaAuditoria().isBefore(hoje.minusMonths(12))) {
                s += 10;
            }
        }
        if (ind == null || ind.entregasTotal() == 0) {
            s += 10;
        } else {
            s += 0.3 * (100.0 * (ind.entregasTotal() - ind.entregasNoPrazo()) / ind.entregasTotal());
        }
        if (ind != null && ind.riscoScreening() != null) {
            s += switch (ind.riscoScreening()) {
                case "CRITICO" -> 40;
                case "ALTO" -> 25;
                case "MEDIO" -> 10;
                default -> 0;
            };
        }
        int r = (int) Math.round(Math.min(100, s));
        return "REPROVADO".equals(status) || "BLOQUEADO".equals(status) ? Math.max(80, r) : r;
    }

    private static Item item(Linha l, Indicadores ind, LocalDate hoje) {
        Integer perf = ind == null || ind.entregasTotal() == 0 ? null
                : Math.round(100f * ind.entregasNoPrazo() / ind.entregasTotal());
        boolean vencida = ind == null || ind.ultimaAuditoria() == null || ind.ultimaAuditoria().isBefore(hoje.minusMonths(12));
        return new Item(l, ind, score(l.status(), ind, hoje), perf, vencida);
    }

    // ------------------------------------------------------------ gravacao

    @Transactional
    public Detalhe criar(Entrada in) {
        UUID id = UUID.randomUUID();
        port.inserir(org(), id, validar(in, null), usuario());
        return detalhe(id);
    }

    @Transactional
    public Detalhe atualizar(UUID id, Entrada in) {
        exigir(id);
        if (in == null || in.version() == null) {
            throw new CamposInvalidosException(Map.of("version", "Campo obrigat\u00f3rio"));
        }
        if (!port.atualizar(org(), id, validar(in, id), in.version())) {
            throw new ConcurrentModificationConflictException("Fornecedor alterado por outro usu\u00e1rio. Recarregue.");
        }
        return detalhe(id);
    }

    @Transactional
    public Detalhe avaliar(UUID id, NovaAvaliacao a) {
        exigir(id);
        Map<String, String> erros = new LinkedHashMap<>();
        LocalDate hoje = LocalDate.now(clock);
        if (a == null || a.dataAuditoria() == null) {
            erros.put("dataAuditoria", "Informe a data da auditoria");
        } else if (a.dataAuditoria().isAfter(hoje)) {
            erros.put("dataAuditoria", "Data no futuro");
        } else if (a.dataAuditoria().isBefore(hoje.minusYears(10))) {
            erros.put("dataAuditoria", "Data muito antiga");
        }
        if (a == null || a.nota() == null || a.nota() < 0 || a.nota() > 100) {
            erros.put("nota", "Nota de 0 a 100");
        }
        int total = a == null || a.entregasTotal() == null ? 0 : a.entregasTotal();
        int prazo = a == null || a.entregasNoPrazo() == null ? 0 : a.entregasNoPrazo();
        if (total < 0 || total > 100000) {
            erros.put("entregasTotal", "Quantidade inv\u00e1lida");
        }
        if (prazo < 0 || prazo > total) {
            erros.put("entregasNoPrazo", "N\u00e3o pode exceder o total de entregas");
        }
        if (!erros.isEmpty()) {
            throw new CamposInvalidosException(erros);
        }
        port.inserirAvaliacao(org(), id, a.dataAuditoria(), a.nota(), total, prazo, Campos.texto(a.observacoes(), 2000),
                usuario());
        return detalhe(id);
    }

    @Transactional
    public void remover(UUID id) {
        if (!port.remover(org(), id)) {
            throw new ResourceNotFoundException("SUPPLIER_NOT_FOUND", "Fornecedor n\u00e3o encontrado");
        }
    }

    private Gravacao validar(Entrada in, UUID excetoId) {
        if (in == null) {
            throw new BusinessRuleException("VALIDATION_ERROR", "Corpo ausente");
        }
        Map<String, String> erros = new LinkedHashMap<>();
        String razao = Campos.texto(in.razaoSocial(), 200);
        if (razao == null || razao.length() < 2) {
            erros.put("razaoSocial", "Informe a raz\u00e3o social");
        }
        String pais = Campos.vazio(in.pais()) ? null : port.paisPorNomeOuCodigo(in.pais()).orElse(null);
        if (pais == null) {
            erros.put("pais", "Selecione o pa\u00eds");
        }
        String doc = in.documento() == null ? "" : in.documento().trim();
        String dig = doc.replaceAll("\\D", "");
        if (doc.isEmpty()) {
            erros.put("documento", "Campo obrigat\u00f3rio");
        } else if ("BR".equals(pais)) {
            if (dig.length() == 14 ? !Campos.cnpj(dig) : dig.length() != 11 || !Campos.cpf(dig)) {
                erros.put("documento", dig.length() == 11 ? "CPF inv\u00e1lido" : "CNPJ inv\u00e1lido");
            }
            doc = dig;
        } else if (!Campos.taxIdValido(doc)) {
            erros.put("documento", "Tax ID inv\u00e1lido");
        }
        String categoria = Campos.vazio(in.categoria()) ? null : in.categoria();
        if (categoria == null || !CATEGORIAS.contains(categoria)) {
            erros.put("categoria", "Selecione a categoria");
        }
        String status = Campos.vazio(in.status()) ? "PENDENTE" : in.status();
        if (!STATUS.contains(status)) {
            erros.put("status", "Status inv\u00e1lido");
        }
        String email = Campos.texto(in.email(), 200);
        if (email != null && !Campos.emailValido(email)) {
            erros.put("email", "E-mail inv\u00e1lido");
        }
        String tel = Campos.texto(in.telefone(), 30);
        if (tel != null && !Campos.telefoneValido(tel)) {
            erros.put("telefone", "Telefone inv\u00e1lido");
        }
        String site = Campos.texto(in.website(), 200);
        if (site != null && !site.matches("(?i)https?://\\S+")) {
            erros.put("website", "Use http:// ou https://");
        }
        int contratos = in.contratosAtivos() == null ? 0 : in.contratosAtivos();
        if (contratos < 0 || contratos > 100000) {
            erros.put("contratosAtivos", "Quantidade inv\u00e1lida");
        }
        if (!erros.isEmpty()) {
            throw new CamposInvalidosException(erros);
        }
        String chave = Campos.chaveDocumento(doc);
        if (port.documentoExiste(org(), chave, excetoId)) {
            throw new CamposInvalidosException(Map.of("documento", "J\u00e1 existe fornecedor com este documento"));
        }
        return new Gravacao(razao, Campos.texto(in.nomeFantasia(), 120), doc, chave, pais, Campos.texto(in.cidade(), 120),
                categoria, status, Campos.texto(in.contatoNome(), 120), email == null ? null : email.toLowerCase(),
                tel, site, contratos, Campos.texto(in.observacoes(), 2000));
    }

    // ------------------------------------------------------------ Preencher com IA

    /** Cartao CNPJ, contrato social, proposta comercial ou invoice do fornecedor (OCR Gemini, CADASTRO_EMPRESA). */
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
        String nome = nomeArquivo == null ? "fornecedor" : nomeArquivo.replaceAll("[\\\\/\\p{Cntrl}]", "_");
        String key = storage.buildKey(org, UUID.randomUUID(), nome.length() > 120 ? nome.substring(0, 120) : nome);
        String uri = storage.upload(key, bytes, mime);
        OcrExtractionUseCase.OcrExtractionView r;
        try {
            r = ocr.extract(new OcrCommand(uri != null ? uri : key, mime, "CADASTRO_EMPRESA"));
        } catch (AiQuotaExceededException e) {
            return RespostaPreenchimentoIa.falha("SEM_FRANQUIA", "Franquia de OCR esgotada. Preencha manualmente.");
        } catch (RuntimeException e) {
            return RespostaPreenchimentoIa.falha("FALHA", "N\u00e3o foi poss\u00edvel ler o documento. Preencha manualmente.");
        }
        @SuppressWarnings("unchecked")
        Map<String, Object> ex = r.extraction() == null ? Map.of() : mapper.convertValue(r.extraction(), Map.class);
        List<Sugestao> s = new ArrayList<>();
        sug(s, "razaoSocial", ex.get("razaoSocial"));
        sug(s, "nomeFantasia", ex.get("nomeFantasia"));
        sug(s, "documento", ex.get("taxId"));
        String paisLido = str(ex.get("pais"));
        if (paisLido != null) {
            String p = port.paisPorNomeOuCodigo(paisLido).orElse(null);
            s.add(new Sugestao("pais", paisLido, p, p == null ? "Pa\u00eds n\u00e3o encontrado; selecione manualmente." : null));
        }
        sug(s, "cidade", ex.get("cidade"));
        sug(s, "contatoNome", ex.get("contatoNome"));
        sug(s, "email", ex.get("email"));
        sug(s, "telefone", ex.get("telefone"));
        sug(s, "website", ex.get("website"));
        return new RespostaPreenchimentoIa("CONCLUIDO", r.completenessScore(), true,
                r.discrepancies() == null ? List.of() : r.discrepancies(), List.copyOf(s));
    }

    public RespostaPreenchimentoIa preencherPorTexto(String texto) {
        var r = preencher.preencher(new PreencherFormularioUseCase.Pedido("Novo Fornecedor", List.of(
                Campo.de("razaoSocial", "Raz\u00e3o social", Tipo.TEXTO), Campo.de("nomeFantasia", "Nome fantasia", Tipo.TEXTO),
                Campo.de("documento", "CNPJ ou Tax ID", Tipo.TEXTO), Campo.de("pais", "Pa\u00eds (nome)", Tipo.TEXTO),
                Campo.de("cidade", "Cidade", Tipo.TEXTO),
                new Campo("categoria", "Categoria", Tipo.OPCAO, CATEGORIAS),
                Campo.de("contatoNome", "Nome do contato", Tipo.TEXTO), Campo.de("email", "E-mail", Tipo.EMAIL),
                Campo.de("telefone", "Telefone", Tipo.TELEFONE), Campo.de("observacoes", "Observa\u00e7\u00f5es", Tipo.TEXTO)),
                texto));
        List<Sugestao> s = new ArrayList<>();
        r.valores().forEach((k, v) -> {
            if (k.equals("pais")) {
                String p = port.paisPorNomeOuCodigo(v).orElse(null);
                s.add(new Sugestao("pais", v, p, p == null ? "Pa\u00eds n\u00e3o encontrado; selecione manualmente." : null));
            } else {
                s.add(new Sugestao(k, v, v, null));
            }
        });
        return new RespostaPreenchimentoIa("CONCLUIDO", Math.min(100, s.size() * 10), true, r.avisos(), s);
    }

    private static void sug(List<Sugestao> s, String campo, Object v) {
        String t = str(v);
        if (t != null) {
            s.add(new Sugestao(campo, t, t.length() > 300 ? t.substring(0, 300) : t, null));
        }
    }

    private static String str(Object v) {
        return v == null || String.valueOf(v).isBlank() || "null".equals(String.valueOf(v)) ? null : String.valueOf(v).trim();
    }

    private Linha exigir(UUID id) {
        return port.porId(org(), id).orElseThrow(() -> new ResourceNotFoundException("SUPPLIER_NOT_FOUND",
                "Fornecedor n\u00e3o encontrado"));
    }

    private static UUID org() {
        return OrganizationContextHolder.current().organizationId().value();
    }

    private static UUID usuario() {
        return OrganizationContextHolder.current().userId();
    }
}
