package com.eip.modules.compliance.application;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;

import com.eip.modules.compliance.domain.model.ComplianceException;
import com.eip.modules.compliance.domain.model.ComplianceException.FieldIssue;
import com.eip.modules.compliance.domain.motor.MotorScreening;
import com.eip.modules.compliance.domain.motor.MotorScreening.EntradaKpi;
import com.eip.modules.compliance.domain.motor.MotorScreening.NivelRisco;
import com.eip.modules.compliance.domain.motor.MotorScreening.Resolucao;
import com.eip.modules.compliance.domain.motor.MotorScreening.StatusCadastral;
import com.eip.modules.compliance.domain.motor.MotorScreening.StatusEfetivo;
import com.eip.modules.compliance.domain.motor.MotorScreening.StatusGravado;
import com.eip.modules.compliance.domain.motor.MotorScreening.StatusSancao;
import com.eip.modules.compliance.domain.motor.MotorScreening.TipoScreening;
import com.eip.modules.compliance.domain.port.out.DueDiligencePort;
import com.eip.modules.compliance.domain.port.out.DueDiligencePort.Arquivo;
import com.eip.modules.compliance.domain.port.out.DueDiligencePort.Gravacao;
import com.eip.modules.compliance.domain.port.out.DueDiligencePort.Linha;
import com.eip.modules.compliance.domain.port.out.SancoesPort;
import com.eip.modules.compliance.domain.sancoes.DocumentoValidator;
import com.eip.modules.document.api.StoragePort;
import com.eip.platform.tenant.OrganizationContextHolder;

/**
 * Tela Due Diligence (Requisitos 6 a 9): Nova Screening com validacao de CPF/CNPJ/Tax ID, SLA por tipo, verificacoes
 * pelo Motor_Screening (SANCOES pelo Motor_Correspondencia; PEP/AML Nao_Configurado sem lista; KYC por documento e
 * vinculo com cadastro), KPIs, abas, Resolucao com justificativa e versao, evidencias no Cloud Storage e CSV.
 */
@Service
public class DueDiligenceApplicationService {

    public static final String MSG_ABERTO = "J\u00e1 existe screening em aberto para esta entidade";
    private static final ZoneId FUSO = ZoneId.of("America/Sao_Paulo");
    private static final MotorScreening MOTOR = new MotorScreening();
    private static final int PAGINA_PADRAO = 20;
    private static final int PAGINA_MAX = 100;

    private final DueDiligencePort port;
    private final SancoesPort sancoesPort;
    private final SancoesApplicationService sancoes;
    private final StoragePort storage;
    private final TransactionOperations tx;
    private final Clock clock;

    @Autowired
    public DueDiligenceApplicationService(DueDiligencePort port, SancoesPort sancoesPort,
            SancoesApplicationService sancoes, StoragePort storage, TransactionOperations tx) {
        this(port, sancoesPort, sancoes, storage, tx, Clock.system(FUSO));
    }

    public DueDiligenceApplicationService(DueDiligencePort port, SancoesPort sancoesPort,
            SancoesApplicationService sancoes, StoragePort storage, TransactionOperations tx, Clock clock) {
        this.port = port;
        this.sancoesPort = sancoesPort;
        this.sancoes = sancoes;
        this.storage = storage;
        this.tx = tx;
        this.clock = clock;
    }

    public record Filtro(String q, String tipoScreening, String risco, String aba) {
    }

    /** Screening com status efetivo e dias restantes de SLA calculados na Data_Consulta. */
    public record Item(Linha linha, StatusEfetivo statusEfetivo, Long diasRestantesSla) {
    }

    public record Pagina(List<Item> itens, long total, int page, int size) {
    }

    public record Kpis(int total, int pendentes, int sinalizados, int concluidos, int expirados,
            BigDecimal tempoMedioResolucaoDias, String semDadosMotivo) {
    }

    public record Entrada(String entidadeNome, String entidadeRef, String tipoPessoa, String pais, String documento,
            String tipoScreening, UUID analistaId) {
    }

    public record Detalhe(Item item, List<DueDiligencePort.VerificacaoCadastral> verificacoes,
            List<SancoesPort.Verificacao> sancoes, List<DueDiligencePort.Evento> historico, List<Arquivo> arquivos) {
    }

    // ------------------------------------------------------------ consultas

    public Pagina listar(Filtro f, Integer page, Integer size) {
        UUID org = org();
        LocalDate hoje = hoje();
        int s = size == null || size <= 0 ? PAGINA_PADRAO : Math.min(size, PAGINA_MAX);
        int p = page == null || page < 0 ? 0 : page;
        List<Item> todos = tx.execute(st -> itens(org, hoje)).stream().filter(i -> filtra(i, f, true)).toList();
        return new Pagina(todos.stream().skip((long) p * s).limit(s).toList(), todos.size(), p, s);
    }

    public List<Item> todos(Filtro f) {
        UUID org = org();
        LocalDate hoje = hoje();
        return tx.execute(st -> itens(org, hoje)).stream().filter(i -> filtra(i, f, true)).toList();
    }

    /** KPIs com os filtros em vigor e sem a aba (Requisito 6.1). */
    public Kpis kpis(Filtro f) {
        UUID org = org();
        LocalDate hoje = hoje();
        return tx.execute(st -> {
            List<EntradaKpi> entradas = new ArrayList<>();
            for (Linha l : port.listar(org)) {
                List<StatusSancao> sanc = statusSancoes(org, l.id());
                Item i = item(l, sanc, hoje);
                if (!filtra(i, f, false)) {
                    continue;
                }
                entradas.add(new EntradaKpi(gravado(l), resolucao(l), l.prazoSla(), sanc, risco(l),
                        l.criadoEm().atZone(FUSO).toLocalDate(),
                        l.resolvidoEm() == null ? null : l.resolvidoEm().atZone(FUSO).toLocalDate()));
            }
            MotorScreening.Kpis k = MOTOR.calcularKpis(entradas, hoje);
            return new Kpis(k.total(), k.pendentes(), k.sinalizados(), k.concluidos(), k.expirados(),
                    k.tempoMedioResolucaoDias(), k.semDadosMotivo());
        });
    }

    public Detalhe detalhe(UUID id) {
        UUID org = org();
        LocalDate hoje = hoje();
        return tx.execute(st -> {
            Linha l = exigir(org, id);
            return new Detalhe(item(l, statusSancoes(org, id), hoje), port.verificacoes(org, id),
                    sancoesPort.porScreening(org, id), port.historico(org, id), port.arquivos(org, id));
        });
    }

    public List<DueDiligencePort.Entidade> entidades() {
        UUID org = org();
        return tx.execute(s -> port.entidades(org));
    }

    public List<DueDiligencePort.Opcao> analistas() {
        UUID org = org();
        return tx.execute(s -> port.analistas(org));
    }

    // ------------------------------------------------------------ Nova Screening

    public Detalhe criar(Entrada in) {
        UUID org = org();
        UUID usuario = usuario();
        LocalDate hoje = hoje();
        Validado v = validar(in);
        UUID id = UUID.randomUUID();
        tx.executeWithoutResult(st -> {
            if (!port.usuarioDoTenant(org, v.analista() == null ? usuario : v.analista())) {
                throw ComplianceException.unprocessable("VALIDATION_ERROR", "analystId", "Analista n\u00e3o encontrado");
            }
            String doc = DocumentoValidator.digitos(v.documento()).isEmpty() ? v.documento().toUpperCase(Locale.ROOT)
                    : null;
            for (Item i : itens(org, hoje)) {
                Linha l = i.linha();
                boolean aberto = i.statusEfetivo() == StatusEfetivo.PENDENTE
                        || i.statusEfetivo() == StatusEfetivo.EM_ANALISE || i.statusEfetivo() == StatusEfetivo.SINALIZADO;
                if (aberto && v.tipo().name().equals(l.tipoScreening()) && mesmoDocumento(l.documento(), v.documento(), doc)) {
                    throw ComplianceException.conflict("DUPLICATE_OPEN_SCREENING", MSG_ABERTO);
                }
            }
            LocalDate sla = MOTOR.calcularSla(hoje, v.tipo(), Map.of());
            port.inserir(org, id, new Gravacao(v.nome(), v.legado(), v.tipoPessoa(), v.pais(), v.documento(),
                    v.tipo().name(), NivelRisco.BAIXO.name(), v.analista() == null ? usuario : v.analista(), sla),
                    Instant.now(clock));
            port.registrarEvento(org, id, "Cria\u00e7\u00e3o", "{\"tipo\":\"" + v.tipo() + "\",\"prazoSla\":\"" + sla + "\"}",
                    usuario);
            executarVerificacoes(org, usuario, id, v);
        });
        return detalhe(id);
    }

    /** Re-executa as verificacoes de um screening aberto (ex.: depois de importar uma lista). */
    public Detalhe reverificar(UUID id) {
        UUID org = org();
        UUID usuario = usuario();
        tx.executeWithoutResult(st -> {
            Linha l = exigir(org, id);
            if (l.resolucao() != null) {
                throw ComplianceException.conflict("ALREADY_RESOLVED", "Screening j\u00e1 resolvido");
            }
            TipoScreening tipo = l.tipoScreening() == null ? TipoScreening.KYC : TipoScreening.valueOf(l.tipoScreening());
            executarVerificacoes(org, usuario, id, new Validado(l.entidadeNome(), l.tipoPessoa(), l.pais(),
                    l.documento(), tipo, l.analistaId(), "OTHER", null));
            port.registrarEvento(org, id, "Reverifica\u00e7\u00e3o", null, usuario);
        });
        return detalhe(id);
    }

    private void executarVerificacoes(UUID org, UUID usuario, UUID id, Validado v) {
        List<StatusSancao> sanc = new ArrayList<>();
        List<StatusCadastral> cad = new ArrayList<>();
        switch (v.tipo()) {
            case SANCOES -> {
                boolean configurado = sancoesPort.listas(org).stream().anyMatch(SancoesPort.Lista::ativa);
                if (!configurado) {
                    port.registrarVerificacao(org, id, "SANCOES", "NAO_CONFIGURADO",
                            SancoesApplicationService.MOTIVO_NAO_CONFIGURADO, usuario);
                    cad.add(StatusCadastral.NAO_CONFIGURADO);
                } else {
                    String tipoSancao = "PESSOA".equals(v.tipoPessoa()) ? "PESSOA_FISICA" : "PESSOA_JURIDICA";
                    for (SancoesPort.Verificacao r : sancoes.verificar(new SancoesApplicationService.EntidadeEntrada(
                            v.nome(), v.documento(), v.pais(), tipoSancao), id)) {
                        sanc.add(StatusSancao.valueOf(r.status()));
                    }
                    boolean match = sanc.stream().anyMatch(s -> s != StatusSancao.SEM_MATCH
                            && s != StatusSancao.FALSO_POSITIVO);
                    port.registrarVerificacao(org, id, "SANCOES", match ? "SINALIZADO" : "CONFORME",
                            match ? "Correspond\u00eancia em lista de san\u00e7\u00f5es" : "Sem correspond\u00eancia nas listas ativas",
                            usuario);
                }
            }
            case KYC -> {
                boolean vinculado = port.entidades(org).stream().anyMatch(e -> mesmoDocumento(e.documento(),
                        v.documento(), null));
                StatusCadastral s = vinculado ? StatusCadastral.CONFORME : StatusCadastral.PENDENTE;
                cad.add(s);
                port.registrarVerificacao(org, id, "KYC", s.name(), (vinculado
                        ? "Documento v\u00e1lido e vinculado ao cadastro"
                        : "Documento v\u00e1lido; entidade n\u00e3o vinculada ao cadastro do Tenant")
                        + ". Situa\u00e7\u00e3o cadastral em \u00f3rg\u00e3o p\u00fablico: Sem fonte configurada.", usuario);
            }
            case PEP, AML -> {
                port.registrarVerificacao(org, id, v.tipo().name(), "NAO_CONFIGURADO", "Lista n\u00e3o configurada",
                        usuario);
                cad.add(StatusCadastral.NAO_CONFIGURADO);
            }
        }
        NivelRisco risco = MOTOR.calcularRisco(sanc, cad);
        port.atualizarAvaliacao(org, id, risco.name(), null);
        port.registrarEvento(org, id, "Verifica\u00e7\u00e3o " + v.tipo(), "{\"risco\":\"" + risco + "\"}", usuario);
    }

    // ------------------------------------------------------------ Resolucao

    public Detalhe resolver(UUID id, String resolucao, String justificativa, Long version, UUID novoAnalista) {
        UUID org = org();
        UUID usuario = usuario();
        Resolucao r;
        try {
            r = Resolucao.valueOf(resolucao == null ? "" : resolucao);
        } catch (IllegalArgumentException e) {
            throw ComplianceException.unprocessable("VALIDATION_ERROR", "resolution", "Informe a resolu\u00e7\u00e3o");
        }
        String j = justificativa == null ? "" : justificativa.trim();
        if (j.length() < 20) {
            throw ComplianceException.unprocessable("VALIDATION_ERROR", "justification", "Informe ao menos 20 caracteres");
        }
        if (version == null) {
            throw ComplianceException.unprocessable("VALIDATION_ERROR", "version", "Campo obrigat\u00f3rio");
        }
        tx.executeWithoutResult(st -> {
            Linha l = exigir(org, id);
            if (l.resolucao() != null || "CONCLUIDO".equals(l.status())) {
                throw ComplianceException.conflict("ALREADY_RESOLVED", "Screening j\u00e1 resolvido");
            }
            boolean ok;
            if (r == Resolucao.ESCALAR) {
                if (novoAnalista != null && !port.usuarioDoTenant(org, novoAnalista)) {
                    throw ComplianceException.unprocessable("VALIDATION_ERROR", "analystId", "Analista n\u00e3o encontrado");
                }
                ok = port.escalar(org, id, novoAnalista, version);
            } else {
                ok = port.resolver(org, id, r.name(), j, usuario, version);
            }
            if (!ok) {
                throw ComplianceException.conflict("CONCURRENT_MODIFICATION", RegulamentacaoApplicationService.MSG_VERSAO);
            }
            port.registrarEvento(org, id, r == Resolucao.ESCALAR ? "Escalada" : "Resolu\u00e7\u00e3o",
                    "{\"resolucao\":\"" + r + "\",\"justificativa\":" + json(j) + "}", usuario);
        });
        return detalhe(id);
    }

    public Arquivo anexarEvidencia(UUID id, String nomeArquivo, byte[] bytes) {
        UUID org = org();
        UUID usuario = usuario();
        String mime = LicencaArquivoValidator.validar(bytes);
        tx.executeWithoutResult(st -> exigir(org, id));
        UUID arqId = UUID.randomUUID();
        String nome = LicencaArquivoValidator.nomeSeguro(nomeArquivo);
        String key = storage.buildKey(org, arqId, nome);
        storage.upload(key, bytes, mime);
        Arquivo a = new Arquivo(arqId, id, key, nome, mime, bytes.length, Instant.now(clock));
        tx.executeWithoutResult(st -> {
            port.inserirArquivo(org, a, usuario);
            port.registrarEvento(org, id, "Evid\u00eancia anexada", "{\"arquivo\":" + json(nome) + "}", usuario);
        });
        return a;
    }

    public StoragePort.SignedUrl download(UUID id, UUID arquivoId) {
        UUID org = org();
        Arquivo a = tx.execute(st -> port.arquivo(org, id, arquivoId).orElseThrow(() -> ComplianceException.notFound(
                "FILE_NOT_FOUND", "Arquivo n\u00e3o encontrado")));
        return storage.signedDownload(a.storageKey());
    }

    public byte[] csv(Filtro f) {
        List<List<String>> linhas = todos(f).stream().map(i -> {
            Linha l = i.linha();
            return List.of(l.entidadeNome(), nvl(l.paisNome() != null ? l.paisNome() : l.pais()), nvl(l.tipoPessoa()),
                    nvl(l.documento()), nvl(l.tipoScreening()), i.statusEfetivo().name(), nvl(l.risco()),
                    nvl(l.analistaNome()), l.criadoEm().atZone(FUSO).toLocalDate().toString(),
                    l.prazoSla() == null ? "" : l.prazoSla().toString(), nvl(l.resolucao()));
        }).toList();
        return CsvCompliance.gerar(List.of("Entidade", "Pa\u00eds", "Tipo", "Documento", "Screening", "Status", "Risco",
                "Analista", "Criado em", "Prazo SLA", "Resolu\u00e7\u00e3o"), linhas);
    }

    // ------------------------------------------------------------ auxiliares

    private record Validado(String nome, String tipoPessoa, String pais, String documento, TipoScreening tipo,
            UUID analista, String legado, String ref) {
    }

    private Validado validar(Entrada in) {
        if (in == null) {
            throw ComplianceException.unprocessable("VALIDATION_ERROR", "body", "Corpo ausente");
        }
        List<FieldIssue> erros = new ArrayList<>();
        String nome = in.entidadeNome() == null ? "" : in.entidadeNome().trim();
        if (nome.length() < 2) {
            erros.add(new FieldIssue("entityName", "Informe o nome da entidade"));
        }
        String tipoPessoa = in.tipoPessoa();
        if (!"PESSOA".equals(tipoPessoa) && !"EMPRESA".equals(tipoPessoa)) {
            erros.add(new FieldIssue("entityType", "Informe Pessoa ou Empresa"));
        }
        String pais = in.pais() == null ? "" : in.pais().trim().toUpperCase(Locale.ROOT);
        if (pais.isEmpty() || port.nomePais(pais) == null) {
            erros.add(new FieldIssue("country", "Informe o pa\u00eds"));
        }
        TipoScreening tipo = null;
        try {
            tipo = TipoScreening.valueOf(in.tipoScreening() == null ? "" : in.tipoScreening());
        } catch (IllegalArgumentException e) {
            erros.add(new FieldIssue("screeningType", "Informe o tipo de screening"));
        }
        String doc = in.documento() == null ? "" : in.documento().trim();
        if (doc.isEmpty()) {
            erros.add(new FieldIssue("taxId", "Informe o CPF, CNPJ ou Tax ID"));
        } else if ("BR".equals(pais)) {
            if ("PESSOA".equals(tipoPessoa) && !DocumentoValidator.cpfValido(doc)) {
                erros.add(new FieldIssue("taxId", "CPF inv\u00e1lido"));
            } else if ("EMPRESA".equals(tipoPessoa) && !DocumentoValidator.cnpjValido(doc)) {
                erros.add(new FieldIssue("taxId", "CNPJ inv\u00e1lido"));
            }
            doc = DocumentoValidator.digitos(doc);
        } else if (!DocumentoValidator.taxIdValido(doc)) {
            erros.add(new FieldIssue("taxId", "Tax ID inv\u00e1lido"));
        }
        if (!erros.isEmpty()) {
            throw ComplianceException.unprocessable("VALIDATION_ERROR", "Dados inv\u00e1lidos.", erros);
        }
        String ref = in.entidadeRef();
        String legado = ref == null ? "OTHER" : ref.startsWith("CLIENTE:") ? "CUSTOMER"
                : ref.startsWith("TRANSPORTADORA:") ? "SUPPLIER" : ref.startsWith("EMPRESA:") ? "PARTNER" : "OTHER";
        return new Validado(nome, tipoPessoa, pais, doc, tipo, in.analistaId(), legado, ref);
    }

    private List<Item> itens(UUID org, LocalDate hoje) {
        List<Item> out = new ArrayList<>();
        for (Linha l : port.listar(org)) {
            out.add(item(l, statusSancoes(org, l.id()), hoje));
        }
        return out;
    }

    private List<StatusSancao> statusSancoes(UUID org, UUID screeningId) {
        return sancoesPort.porScreening(org, screeningId).stream().map(v -> StatusSancao.valueOf(v.status())).toList();
    }

    private static Item item(Linha l, List<StatusSancao> sanc, LocalDate hoje) {
        StatusEfetivo s = MOTOR.calcularStatusEfetivo(gravado(l), resolucao(l), l.prazoSla(), sanc, risco(l), hoje);
        Long dias = s == StatusEfetivo.CONCLUIDO || l.prazoSla() == null ? null
                : java.time.temporal.ChronoUnit.DAYS.between(hoje, l.prazoSla());
        return new Item(l, s, dias);
    }

    private static boolean filtra(Item i, Filtro f, boolean comAba) {
        if (f == null) {
            return true;
        }
        Linha l = i.linha();
        String q = RegulamentacaoApplicationService.normalizar(f.q());
        String qd = q.replaceAll("\\D", "");
        boolean busca = q.isEmpty() || RegulamentacaoApplicationService.normalizar(l.entidadeNome()).contains(q)
                || (!qd.isEmpty() && l.documento() != null && l.documento().replaceAll("\\D", "").contains(qd))
                || (l.documento() != null && l.documento().toLowerCase(Locale.ROOT).contains(q));
        boolean tipo = blank(f.tipoScreening()) || f.tipoScreening().equals(l.tipoScreening());
        boolean risco = blank(f.risco()) || f.risco().equals(l.risco());
        boolean aba = !comAba || blank(f.aba()) || f.aba().equals(i.statusEfetivo().name())
                || ("PENDENTE".equals(f.aba()) && i.statusEfetivo() == StatusEfetivo.EM_ANALISE);
        return busca && tipo && risco && aba;
    }

    private static boolean mesmoDocumento(String a, String b, String alfa) {
        if (a == null || b == null) {
            return false;
        }
        String da = a.replaceAll("[^A-Za-z0-9]", "").toUpperCase(Locale.ROOT);
        String db = b.replaceAll("[^A-Za-z0-9]", "").toUpperCase(Locale.ROOT);
        return !da.isEmpty() && da.equals(db);
    }

    private static StatusGravado gravado(Linha l) {
        return switch (l.status() == null ? "" : l.status()) {
            case "EM_ANALISE" -> StatusGravado.EM_ANALISE;
            case "CONCLUIDO", "APROVADO", "REPROVADO" -> StatusGravado.CONCLUIDO;
            default -> StatusGravado.PENDENTE;
        };
    }

    private static Resolucao resolucao(Linha l) {
        return l.resolucao() == null || "ESCALAR".equals(l.resolucao()) ? null : Resolucao.valueOf(l.resolucao());
    }

    private static NivelRisco risco(Linha l) {
        try {
            return l.risco() == null ? null : NivelRisco.valueOf(l.risco());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private Linha exigir(UUID org, UUID id) {
        return port.porId(org, id).orElseThrow(() -> ComplianceException.notFound("SCREENING_NOT_FOUND",
                "Screening n\u00e3o encontrado"));
    }

    private static String json(String s) {
        return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "") + "\"";
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }

    private static String nvl(String s) {
        return s == null ? "" : s;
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
}
