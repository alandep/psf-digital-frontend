package com.eip.modules.compliance.application;

import java.net.URI;
import java.text.Normalizer;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.eip.modules.compliance.api.LicencaIndicadoresPort;
import com.eip.modules.compliance.api.RegulamentacaoIndicadoresPort;
import com.eip.modules.compliance.domain.model.ComplianceException;
import com.eip.modules.compliance.domain.model.ComplianceException.FieldIssue;
import com.eip.modules.compliance.domain.model.Criticidade;
import com.eip.modules.compliance.domain.model.RegulamentacaoCategoria;
import com.eip.modules.compliance.domain.model.RegulamentacaoStatus;
import com.eip.modules.compliance.domain.model.RegulamentacaoTipo;
import com.eip.modules.compliance.domain.port.out.RegulamentacaoPort;
import com.eip.modules.compliance.domain.port.out.RegulamentacaoPort.ContagemPar;
import com.eip.modules.compliance.domain.port.out.RegulamentacaoPort.Gravacao;
import com.eip.modules.compliance.domain.port.out.RegulamentacaoPort.Linha;
import com.eip.modules.compliance.domain.port.out.RegulamentacaoPort.ParMatriz;
import com.eip.modules.compliance.domain.port.out.RestricaoRegulatoriaPort;
import com.eip.modules.compliance.domain.port.out.RestricaoRegulatoriaPort.Restricao;
import com.eip.modules.compliance.domain.regulamentacao.MotorRegulatorio;
import com.eip.modules.compliance.domain.regulamentacao.MotorRegulatorio.DadosOperacionais;
import com.eip.modules.compliance.domain.regulamentacao.MotorRegulatorio.EntradaImpacto;
import com.eip.modules.compliance.domain.regulamentacao.MotorRegulatorio.EntradaKpis;
import com.eip.modules.compliance.domain.regulamentacao.MotorRegulatorio.EntradaMatriz;
import com.eip.modules.compliance.domain.regulamentacao.MotorRegulatorio.EntradaRegulamentacao;
import com.eip.modules.compliance.domain.regulamentacao.MotorRegulatorio.Kpis;
import com.eip.modules.compliance.domain.regulamentacao.MotorRegulatorio.LinhaMatriz;
import com.eip.modules.compliance.domain.regulamentacao.MotorRegulatorio.NaoConformidade;
import com.eip.modules.compliance.domain.regulamentacao.MotorRegulatorio.ResultadoImpacto;
import com.eip.modules.compliance.api.ExportacaoLeituraPort;
import com.eip.modules.customs.api.CertificadosVigentesPort;
import com.eip.platform.tenant.OrganizationContextHolder;

/**
 * Tela Regulamentacoes (Requisitos 1 a 5): cadastro com versao e historico, lista com filtros, KPIs, Analisar
 * Impacto e Matriz_Pais_Produto. Todo calculo e delegado ao {@link MotorRegulatorio} com a Data_Consulta do relogio
 * injetado; nada aqui chama IA.
 */
@Service
public class RegulamentacaoApplicationService implements RegulamentacaoIndicadoresPort {

    public static final String MSG_VERSAO = "Registro alterado por outro usu\u00e1rio";
    private static final ZoneId FUSO = ZoneId.of("America/Sao_Paulo");
    private static final int PAGINA_PADRAO = 20;
    private static final int PAGINA_MAX = 100;

    private final RegulamentacaoPort port;
    private final RestricaoRegulatoriaPort restricoes;
    private final CertificadosVigentesPort certificados;
    private final ExportacaoLeituraPort exportacoes;
    private final LicencaIndicadoresPort licencas;
    private final Clock clock;

    @Autowired
    public RegulamentacaoApplicationService(RegulamentacaoPort port, RestricaoRegulatoriaPort restricoes,
            CertificadosVigentesPort certificados, ExportacaoLeituraPort exportacoes,
            LicencaIndicadoresPort licencas) {
        this(port, restricoes, certificados, exportacoes, licencas, Clock.system(FUSO));
    }

    public RegulamentacaoApplicationService(RegulamentacaoPort port, RestricaoRegulatoriaPort restricoes,
            CertificadosVigentesPort certificados, ExportacaoLeituraPort exportacoes,
            LicencaIndicadoresPort licencas, Clock clock) {
        this.port = port;
        this.restricoes = restricoes;
        this.certificados = certificados;
        this.exportacoes = exportacoes;
        this.licencas = licencas;
        this.clock = clock;
    }

    // ------------------------------------------------------------ tipos de entrada e saida

    /** Corpo de cadastro e edicao; {@code version} so na edicao. */
    public record Entrada(String numeroOficial, String titulo, String descricao, String paisCodigo, UUID orgaoId,
            String categoria, String tipo, String status, String criticidade, LocalDate dataPublicacao,
            LocalDate vigenciaInicio, LocalDate vigenciaFim, String fonteOficial, String urlOficial,
            List<UUID> produtos, List<String> ncms, Long version) {
    }

    /** Filtros da lista (Requisito 3.1), combinados com E. */
    public record Filtro(String q, String categoria, String tipo, String status, String pais, UUID produtoId,
            String criticidade) {
    }

    /** Linha da lista com o status efetivo, o score e as operacoes afetadas calculados. */
    public record Item(Linha linha, RegulamentacaoStatus statusEfetivo, int scoreRisco, long operacoesAfetadas) {
    }

    public record Pagina(List<Item> itens, long total, int page, int size) {
    }

    /** Detalhe: item, historico, arquivos e o impacto da regulamentacao. */
    public record Detalhe(Item item, List<RegulamentacaoPort.Evento> historico,
            List<RegulamentacaoPort.Arquivo> arquivos, ResultadoImpacto impacto) {
    }

    public record LinhaMatrizView(String paisCodigo, String paisNome, UUID produtoId, String produtoNome,
            LinhaMatriz calculo, List<Referencia> referencias) {
    }

    public record Referencia(String kind, String id, String rotulo) {
    }

    public record PaginaMatriz(List<LinhaMatrizView> itens, long total, int page, int size) {
    }

    // ------------------------------------------------------------ consultas

    @Transactional(readOnly = true)
    public Pagina listar(Filtro f, Integer page, Integer size) {
        UUID org = org();
        LocalDate hoje = hoje();
        int s = size == null || size <= 0 ? PAGINA_PADRAO : Math.min(size, PAGINA_MAX);
        int p = page == null || page < 0 ? 0 : page;
        List<Linha> todas = filtrar(port.listar(org), f, hoje);
        DadosOperacionais dados = port.dadosOperacionais(org);
        List<Item> itens = todas.stream().skip((long) p * s).limit(s).map(l -> item(l, dados, hoje)).toList();
        return new Pagina(itens, todas.size(), p, s);
    }

    @Transactional(readOnly = true)
    public Kpis kpis() {
        UUID org = org();
        LocalDate hoje = hoje();
        List<Linha> todas = port.listar(org);
        Map<UUID, List<LocalDate>> historico = port.datasHistorico(org);
        List<EntradaRegulamentacao> regs = todas.stream().map(l -> new EntradaRegulamentacao(l.id().toString(),
                l.paisCodigo(), RegulamentacaoStatus.valueOf(l.status()), Criticidade.valueOf(l.criticidade()),
                l.vigenciaInicio(), l.vigenciaFim(), historico.getOrDefault(l.id(), List.of()))).toList();
        DadosOperacionais dados = port.dadosOperacionais(org);
        List<EntradaImpacto> ativas = todas.stream()
                .filter(l -> MotorRegulatorio.estaAtiva(entrada(l, historico), hoje))
                .map(RegulamentacaoApplicationService::impacto).toList();
        long operacoes = MotorRegulatorio.calcularMotorImpacto(ativas, dados, hoje).operacoesImpactadas();
        long licencasAVencer = licencas.indicadores().vencendo30Dias();
        long certVencendo = port.certificadosVencendo(org, hoje,
                hoje.plusDays(MotorRegulatorio.JANELA_VENCIMENTO_DIAS));
        return MotorRegulatorio.calcularKpis(new EntradaKpis(regs, operacoes, naoConformidades(org, hoje),
                licencasAVencer, certVencendo), hoje);
    }

    @Override
    @Transactional(readOnly = true)
    public Indicadores indicadores() {
        Kpis k = kpis();
        return new Indicadores(k.regulamentacoesAtivas(), k.naoConformidades(), k.riscosCriticos(),
                k.obrigacoesProxVencimento());
    }

    @Transactional(readOnly = true)
    public Detalhe detalhe(UUID id) {
        UUID org = org();
        LocalDate hoje = hoje();
        Linha l = exigir(org, id);
        DadosOperacionais dados = port.dadosOperacionais(org);
        ResultadoImpacto impacto = MotorRegulatorio.calcularMotorImpacto(impacto(l), dados, hoje);
        return new Detalhe(item(l, dados, hoje), port.historico(org, id), port.arquivos(org, id), impacto);
    }

    /**
     * Analisar Impacto (Requisito 4): de uma regulamentacao ou, sem id, consolidado das ativas. Grava o evento no
     * historico de cada regulamentacao analisada.
     */
    @Transactional
    public ResultadoImpacto analisarImpacto(UUID id) {
        UUID org = org();
        LocalDate hoje = hoje();
        DadosOperacionais dados = port.dadosOperacionais(org);
        List<Linha> alvo;
        if (id != null) {
            alvo = List.of(exigir(org, id));
        } else {
            Map<UUID, List<LocalDate>> historico = port.datasHistorico(org);
            alvo = port.listar(org).stream()
                    .filter(l -> MotorRegulatorio.estaAtiva(entrada(l, historico), hoje)).toList();
        }
        ResultadoImpacto r = MotorRegulatorio.calcularMotorImpacto(
                alvo.stream().map(RegulamentacaoApplicationService::impacto).toList(), dados, hoje);
        String escopo = id == null ? "CONSOLIDADO" : "REGULAMENTACAO";
        String detalhes = "{\"escopo\":\"" + escopo + "\",\"exportacoes\":" + r.exportacoesAfetadas().size()
                + ",\"embarques\":" + r.embarquesAfetados().size() + ",\"licencas\":" + r.licencasAfetadas().size()
                + ",\"certificados\":" + r.certificadosAfetados().size() + "}";
        for (Linha l : alvo) {
            port.registrarEvento(org, l.id(), usuario(), "An\u00e1lise de impacto", null, null, null, detalhes);
        }
        return r;
    }

    /** Matriz_Pais_Produto (Requisito 5), filtravel por pais e produto, paginada. */
    @Transactional(readOnly = true)
    public PaginaMatriz matriz(String pais, UUID produtoId, Integer page, Integer size) {
        UUID org = org();
        LocalDate hoje = hoje();
        int s = size == null || size <= 0 ? PAGINA_PADRAO : Math.min(size, PAGINA_MAX);
        int p = page == null || page < 0 ? 0 : page;
        List<ParMatriz> pares = port.paresMatriz(org).stream()
                .filter(x -> pais == null || pais.isBlank() || pais.equalsIgnoreCase(x.paisCodigo()))
                .filter(x -> produtoId == null || produtoId.equals(x.produtoId())).toList();
        List<ParMatriz> pagina = pares.stream().skip((long) p * s).limit(s).toList();
        if (pagina.isEmpty()) {
            return new PaginaMatriz(List.of(), pares.size(), p, s);
        }
        Map<UUID, List<LocalDate>> historico = port.datasHistorico(org);
        List<Linha> ativas = port.listar(org).stream()
                .filter(l -> MotorRegulatorio.estaAtiva(entrada(l, historico), hoje)).toList();
        List<Restricao> vigentes = restricoes.listar(org).stream().filter(r -> vigente(r, hoje)).toList();
        Map<String, ContagemPar> contagens = new LinkedHashMap<>();
        for (ContagemPar c : port.contagensPorPar(org, hoje)) {
            contagens.put(chave(c.paisCodigo(), c.produtoId()), c);
        }
        List<ExportacaoLeituraPort.Exportacao> abertas = exportacoes.naoConcluidas(org);
        List<LinhaMatrizView> out = new ArrayList<>();
        for (ParMatriz par : pagina) {
            out.add(linhaMatriz(org, hoje, par, ativas, vigentes, contagens.get(chave(par.paisCodigo(),
                    par.produtoId())), abertas));
        }
        return new PaginaMatriz(out, pares.size(), p, s);
    }

    private LinhaMatrizView linhaMatriz(UUID org, LocalDate hoje, ParMatriz par, List<Linha> ativas,
            List<Restricao> vigentes, ContagemPar contagem, List<ExportacaoLeituraPort.Exportacao> abertas) {
        List<Referencia> refs = new ArrayList<>();
        boolean embargo = false;
        int outras = 0;
        for (Restricao r : vigentes) {
            if (par.paisCodigo().equalsIgnoreCase(r.paisCodigo()) && par.produtoId().equals(r.productId())) {
                if ("EMBARGO".equals(r.tipo()) || "PROIBICAO".equals(r.tipo())) {
                    embargo = true;
                } else {
                    outras++;
                }
                refs.add(new Referencia("RESTRICAO", r.id().toString(), r.tipo() + " - " + r.descricao()));
            }
        }
        int regs = 0;
        for (Linha l : ativas) {
            if (alcanca(l, par)) {
                regs++;
                refs.add(new Referencia("REGULAMENTACAO", l.id().toString(), l.numeroOficial() + " - " + l.titulo()));
            }
        }
        // Exigencias de certificado do pais e do NCM: cobertura pela melhor exportacao aberta do par.
        UUID exportacao = abertas.stream()
                .filter(e -> par.paisCodigo().equalsIgnoreCase(trim(e.paisDestino()))
                        && e.itens().stream().anyMatch(i -> par.produtoId().equals(i.produtoId())))
                .map(ExportacaoLeituraPort.Exportacao::id).findFirst().orElse(null);
        int obrigatorias = 0;
        int semCobertura = 0;
        if (par.ncm() != null && !par.ncm().isBlank()) {
            for (CertificadosVigentesPort.Cobertura c : certificados.cobertura(org, exportacao, par.paisCodigo(),
                    par.ncm(), hoje)) {
                if (!"OBRIGATORIO".equals(c.exigencia().nivel())) {
                    continue;
                }
                obrigatorias++;
                if (c.ausente()) {
                    semCobertura++;
                } else {
                    refs.add(new Referencia("CERTIFICADO", c.certificado().id().toString(),
                            c.certificado().tipo() + " " + c.certificado().numero()));
                }
                refs.add(new Referencia("EXIGENCIA", c.exigencia().tipoCertificado(),
                        c.exigencia().tipoCertificado() + " (" + c.exigencia().nivel() + ")"));
            }
        }
        long certVig = contagem == null ? 0 : contagem.certificadosVigentes();
        long licVig = contagem == null ? 0 : contagem.licencasVigentes();
        boolean licencaExigida = contagem != null && contagem.licencasCadastradas() > 0;
        int vencidas = licencaExigida && licVig == 0 ? 1 : 0;
        LinhaMatriz calc = MotorRegulatorio.calcularLinhaMatriz(new EntradaMatriz(embargo, outras, regs, obrigatorias,
                semCobertura, vencidas, licencaExigida, certVig, licVig));
        return new LinhaMatrizView(par.paisCodigo(), par.paisNome(), par.produtoId(), par.produtoNome(), calc,
                List.copyOf(refs));
    }

    // ------------------------------------------------------------ gravacao

    @Transactional
    public Linha criar(Entrada in) {
        UUID org = org();
        Gravacao g = validar(org, in, null);
        UUID id = UUID.randomUUID();
        port.inserir(org, id, g, usuario());
        port.registrarEvento(org, id, usuario(), "Cadastro", null, null, null, null);
        return port.porId(org, id).orElseThrow();
    }

    @Transactional
    public Linha atualizar(UUID id, Entrada in) {
        UUID org = org();
        Linha atual = exigir(org, id);
        if (in.version() == null) {
            throw ComplianceException.unprocessable("VALIDATION_ERROR", "version", "Campo obrigat\u00f3rio");
        }
        Gravacao g = validar(org, in, id);
        if (!port.atualizar(org, id, g, in.version())) {
            throw ComplianceException.conflict("CONCURRENT_MODIFICATION", MSG_VERSAO);
        }
        UUID u = usuario();
        Map<String, String[]> diff = diff(atual, g);
        diff.forEach((campo, v) -> port.registrarEvento(org, id, u, "Altera\u00e7\u00e3o", campo, v[0], v[1], null));
        return port.porId(org, id).orElseThrow();
    }

    private Gravacao validar(UUID org, Entrada in, UUID excetoId) {
        List<FieldIssue> erros = new ArrayList<>();
        String numero = obrigatorio(in.numeroOficial(), "officialNumber", erros);
        String titulo = obrigatorio(in.titulo(), "title", erros);
        String pais = obrigatorio(in.paisCodigo(), "country", erros);
        if (pais != null) {
            pais = pais.toUpperCase(Locale.ROOT);
            if (port.nomePais(pais) == null) {
                erros.add(new FieldIssue("country", "Pa\u00eds n\u00e3o encontrado"));
            }
        }
        if (in.orgaoId() == null) {
            erros.add(new FieldIssue("regulatoryBodyId", "Campo obrigat\u00f3rio"));
        } else if (!port.orgaoExiste(org, in.orgaoId())) {
            erros.add(new FieldIssue("regulatoryBodyId", "Registro n\u00e3o encontrado"));
        }
        String categoria = enumValido(in.categoria(), RegulamentacaoCategoria.class, "category", erros);
        String tipo = enumValido(in.tipo(), RegulamentacaoTipo.class, "regulationType", erros);
        String status = enumValido(in.status(), RegulamentacaoStatus.class, "status", erros);
        String criticidade = enumValido(in.criticidade(), Criticidade.class, "criticality", erros);
        if (in.vigenciaInicio() == null) {
            erros.add(new FieldIssue("effectiveStartDate", "Campo obrigat\u00f3rio"));
        } else if (in.vigenciaFim() != null && in.vigenciaFim().isBefore(in.vigenciaInicio())) {
            erros.add(new FieldIssue("effectiveEndDate", "Fim da vig\u00eancia anterior ao in\u00edcio"));
        }
        String fonte = obrigatorio(in.fonteOficial(), "officialSource", erros);
        String url = obrigatorio(in.urlOficial(), "officialUrl", erros);
        if (url != null && !urlValida(url)) {
            erros.add(new FieldIssue("officialUrl", "Informe uma URL http ou https v\u00e1lida"));
        }
        List<UUID> produtos = in.produtos() == null ? List.of()
                : List.copyOf(new LinkedHashSet<>(in.produtos().stream().filter(Objects::nonNull).toList()));
        for (UUID p : produtos) {
            if (!port.produtoExiste(org, p)) {
                erros.add(new FieldIssue("affectedProducts", "Produto n\u00e3o encontrado"));
                break;
            }
        }
        Set<String> ncms = new LinkedHashSet<>();
        for (String n : in.ncms() == null ? List.<String>of() : in.ncms()) {
            String d = n == null ? "" : n.replaceAll("\\D", "");
            if (d.length() < 2 || d.length() > 8) {
                erros.add(new FieldIssue("affectedNcms", "NCM deve ter de 2 a 8 d\u00edgitos"));
                break;
            }
            ncms.add(d);
        }
        if (!erros.isEmpty()) {
            throw ComplianceException.unprocessable("VALIDATION_ERROR", "Dados inv\u00e1lidos.", erros);
        }
        if (port.numeroExiste(org, pais, in.orgaoId(), numero, excetoId)) {
            throw ComplianceException.conflict("DUPLICATE_REGULATION", "Regulamenta\u00e7\u00e3o j\u00e1 cadastrada");
        }
        return new Gravacao(numero, titulo, blankToNull(in.descricao()), pais, in.orgaoId(), categoria, tipo, status,
                criticidade, in.dataPublicacao(), in.vigenciaInicio(), in.vigenciaFim(), fonte, url, produtos,
                List.copyOf(ncms));
    }

    // ------------------------------------------------------------ auxiliares

    private List<NaoConformidade> naoConformidades(UUID org, LocalDate hoje) {
        List<NaoConformidade> out = new ArrayList<>();
        for (ExportacaoLeituraPort.Exportacao e : exportacoes.naoConcluidas(org)) {
            String pais = trim(e.paisDestino());
            if (pais == null) {
                continue;
            }
            for (ExportacaoLeituraPort.Item i : e.itens()) {
                if (i.ncm() == null || i.ncm().isBlank()) {
                    continue;
                }
                for (CertificadosVigentesPort.Cobertura c : certificados.cobertura(org, e.id(), pais, i.ncm(), hoje)) {
                    if ("OBRIGATORIO".equals(c.exigencia().nivel()) && c.ausente()) {
                        out.add(new NaoConformidade(e.id().toString(), c.exigencia().tipoCertificado(),
                                i.produtoId() == null ? null : i.produtoId().toString()));
                    }
                }
            }
        }
        return out;
    }

    private Item item(Linha l, DadosOperacionais dados, LocalDate hoje) {
        RegulamentacaoStatus efetivo = MotorRegulatorio.calcularStatusEfetivo(
                RegulamentacaoStatus.valueOf(l.status()), l.vigenciaFim(), hoje);
        ResultadoImpacto r = MotorRegulatorio.calcularMotorImpacto(impacto(l), dados, hoje);
        long semCobertura = r.exigencias().stream().filter(e -> !e.coberta()).count();
        int score = MotorRegulatorio.calcularScoreRisco(Criticidade.valueOf(l.criticidade()), efetivo,
                r.operacoesImpactadas(), semCobertura);
        return new Item(l, efetivo, score, r.operacoesImpactadas());
    }

    private static EntradaImpacto impacto(Linha l) {
        return new EntradaImpacto(l.id().toString(), l.paisCodigo(), l.vigenciaInicio(), l.vigenciaFim(),
                l.produtos().stream().map(UUID::toString).toList(), l.ncms(), List.of());
    }

    private static EntradaRegulamentacao entrada(Linha l, Map<UUID, List<LocalDate>> historico) {
        return new EntradaRegulamentacao(l.id().toString(), l.paisCodigo(), RegulamentacaoStatus.valueOf(l.status()),
                Criticidade.valueOf(l.criticidade()), l.vigenciaInicio(), l.vigenciaFim(),
                historico.getOrDefault(l.id(), List.of()));
    }

    private static boolean alcanca(Linha l, ParMatriz par) {
        if (!par.paisCodigo().equalsIgnoreCase(l.paisCodigo())) {
            return false;
        }
        if (l.produtos().contains(par.produtoId())) {
            return true;
        }
        String ncm = par.ncm() == null ? "" : par.ncm().replaceAll("\\D", "");
        return !ncm.isEmpty() && l.ncms().stream().anyMatch(ncm::startsWith);
    }

    private static boolean vigente(Restricao r, LocalDate hoje) {
        return (r.inicio() == null || !r.inicio().isAfter(hoje)) && (r.fim() == null || !r.fim().isBefore(hoje));
    }

    private List<Linha> filtrar(List<Linha> todas, Filtro f, LocalDate hoje) {
        if (f == null) {
            return todas;
        }
        String q = normalizar(f.q());
        return todas.stream()
                .filter(l -> q.isEmpty() || normalizar(l.numeroOficial()).contains(q)
                        || normalizar(l.titulo()).contains(q) || normalizar(l.orgaoSigla()).contains(q)
                        || normalizar(l.orgaoNome()).contains(q))
                .filter(l -> vazio(f.categoria()) || f.categoria().equals(l.categoria()))
                .filter(l -> vazio(f.tipo()) || f.tipo().equals(l.tipo()))
                .filter(l -> vazio(f.criticidade()) || f.criticidade().equals(l.criticidade()))
                .filter(l -> vazio(f.status()) || f.status().equals(MotorRegulatorio.calcularStatusEfetivo(
                        RegulamentacaoStatus.valueOf(l.status()), l.vigenciaFim(), hoje).name()))
                .filter(l -> vazio(f.pais()) || f.pais().equalsIgnoreCase(l.paisCodigo()))
                .filter(l -> f.produtoId() == null || l.produtos().contains(f.produtoId()))
                .sorted(Comparator.comparing(Linha::vigenciaInicio, Comparator.nullsLast(Comparator.reverseOrder()))
                        .thenComparing(Linha::id))
                .toList();
    }

    private static Map<String, String[]> diff(Linha a, Gravacao g) {
        Map<String, String[]> d = new LinkedHashMap<>();
        cmp(d, "officialNumber", a.numeroOficial(), g.numeroOficial());
        cmp(d, "title", a.titulo(), g.titulo());
        cmp(d, "description", a.descricao(), g.descricao());
        cmp(d, "country", a.paisCodigo(), g.paisCodigo());
        cmp(d, "regulatoryBodyId", str(a.orgaoId()), str(g.orgaoId()));
        cmp(d, "category", a.categoria(), g.categoria());
        cmp(d, "regulationType", a.tipo(), g.tipo());
        cmp(d, "status", a.status(), g.status());
        cmp(d, "criticality", a.criticidade(), g.criticidade());
        cmp(d, "publicationDate", str(a.dataPublicacao()), str(g.dataPublicacao()));
        cmp(d, "effectiveStartDate", str(a.vigenciaInicio()), str(g.vigenciaInicio()));
        cmp(d, "effectiveEndDate", str(a.vigenciaFim()), str(g.vigenciaFim()));
        cmp(d, "officialSource", a.fonteOficial(), g.fonteOficial());
        cmp(d, "officialUrl", a.urlOficial(), g.urlOficial());
        cmp(d, "affectedProducts", String.join(",", a.produtos().stream().map(UUID::toString).sorted().toList()),
                String.join(",", g.produtos().stream().map(UUID::toString).sorted().toList()));
        cmp(d, "affectedNcms", String.join(",", a.ncms().stream().sorted().toList()),
                String.join(",", g.ncms().stream().sorted().toList()));
        return d;
    }

    private static void cmp(Map<String, String[]> d, String campo, String antes, String depois) {
        if (!Objects.equals(blankToNull(antes), blankToNull(depois))) {
            d.put(campo, new String[] {antes, depois});
        }
    }

    private Linha exigir(UUID org, UUID id) {
        return port.porId(org, id).orElseThrow(() -> ComplianceException.notFound("REGULATION_NOT_FOUND",
                "Regulamenta\u00e7\u00e3o n\u00e3o encontrada"));
    }

    static boolean urlValida(String url) {
        try {
            URI u = URI.create(url.trim());
            return ("http".equalsIgnoreCase(u.getScheme()) || "https".equalsIgnoreCase(u.getScheme()))
                    && u.getHost() != null && !u.getHost().isBlank();
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private static <E extends Enum<E>> String enumValido(String v, Class<E> tipo, String campo,
            List<FieldIssue> erros) {
        if (v == null || v.isBlank()) {
            erros.add(new FieldIssue(campo, "Campo obrigat\u00f3rio"));
            return null;
        }
        try {
            return Enum.valueOf(tipo, v.trim()).name();
        } catch (IllegalArgumentException e) {
            erros.add(new FieldIssue(campo, "Valor inv\u00e1lido"));
            return null;
        }
    }

    private static String obrigatorio(String v, String campo, List<FieldIssue> erros) {
        if (v == null || v.isBlank()) {
            erros.add(new FieldIssue(campo, "Campo obrigat\u00f3rio"));
            return null;
        }
        return v.trim();
    }

    static String normalizar(String s) {
        if (s == null) {
            return "";
        }
        return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT).trim();
    }

    private static String chave(String pais, UUID produto) {
        return (pais == null ? "" : pais.toUpperCase(Locale.ROOT)) + "|" + produto;
    }

    private static String trim(String s) {
        return s == null || s.isBlank() ? null : s.trim().toUpperCase(Locale.ROOT);
    }

    private static boolean vazio(String s) {
        return s == null || s.isBlank();
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static String str(Object o) {
        return o == null ? null : o.toString();
    }

    LocalDate hoje() {
        return LocalDate.now(clock);
    }

    private static UUID org() {
        return OrganizationContextHolder.current().organizationId().value();
    }

    private static UUID usuario() {
        return OrganizationContextHolder.current().userId();
    }

    /** Combo de produtos afetados (id, nome, NCM) do Tenant. */
    @Transactional(readOnly = true)
    public List<RegulamentacaoPort.Produto> produtos() {
        return port.produtos(org());
    }

    /** Usado pela camada de arquivos/OCR para validar existencia sem duplicar regra. */
    @Transactional(readOnly = true)
    public Linha exigir(UUID id) {
        return exigir(org(), id);
    }
}
