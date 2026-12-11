package com.eip.modules.compliance.application;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;

import com.eip.modules.compliance.ai.ComplianceAiService;
import com.eip.modules.compliance.ai.ComplianceAiService.Insight;
import com.eip.modules.compliance.ai.ComplianceInsightKind;
import com.eip.modules.compliance.api.SancoesIndicadoresPort;
import com.eip.modules.compliance.domain.model.ComplianceException;
import com.eip.modules.compliance.domain.model.ComplianceException.FieldIssue;
import com.eip.modules.compliance.domain.model.OrigemLista;
import com.eip.modules.compliance.domain.model.StatusVerificacaoSancao;
import com.eip.modules.compliance.domain.model.TipoEntidadeSancao;
import com.eip.modules.compliance.domain.port.out.FonteSancoesPort;
import com.eip.modules.compliance.domain.port.out.SancoesPort;
import com.eip.modules.compliance.domain.port.out.SancoesPort.Entrada;
import com.eip.modules.compliance.domain.port.out.SancoesPort.Lista;
import com.eip.modules.compliance.domain.port.out.SancoesPort.NovaVerificacao;
import com.eip.modules.compliance.domain.port.out.SancoesPort.Verificacao;
import com.eip.modules.compliance.domain.sancoes.ArquivoSancoesInvalidoException;
import com.eip.modules.compliance.domain.sancoes.ImportadorSancoes;
import com.eip.modules.compliance.domain.sancoes.MotorCorrespondencia;
import com.eip.modules.compliance.domain.sancoes.MotorCorrespondencia.DecisaoAnterior;
import com.eip.modules.compliance.domain.sancoes.MotorCorrespondencia.EntidadeVerificada;
import com.eip.modules.compliance.domain.sancoes.MotorCorrespondencia.EntradaPersistida;
import com.eip.modules.compliance.domain.sancoes.MotorCorrespondencia.Resultado;
import com.eip.modules.document.api.StoragePort;
import com.eip.platform.tenant.OrganizationContextHolder;

/**
 * Tela Sancoes (Requisitos 10 a 13): listas cadastradas, importadas (CSV) ou lidas de fonte oficial (GET), Nova
 * Verificacao e Re-verificar pelo {@link MotorCorrespondencia}, decisao do analista, KPIs, CSV e resumo de IA. Sem
 * lista configurada o estado e Nao_Configurado: nenhum resultado e inventado. Chamadas externas (storage, fonte,
 * IA) ficam fora das transacoes de banco.
 */
@Service
public class SancoesApplicationService implements SancoesIndicadoresPort {

    public static final double LIMIAR_PADRAO = 0.85;
    public static final long MAX_BYTES = 20L * 1024 * 1024;
    public static final String MOTIVO_NAO_CONFIGURADO = "Nenhuma lista de san\u00e7\u00f5es configurada";
    private static final ZoneId FUSO = ZoneId.of("America/Sao_Paulo");
    private static final int PAGINA_PADRAO = 20;
    private static final int PAGINA_MAX = 100;
    private static final List<String> STATUS_MATCH = List.of("MATCH_POTENCIAL", "MATCH_CONFIRMADO");

    private final SancoesPort port;
    private final FonteSancoesPort fonte;
    private final StoragePort storage;
    private final ComplianceAiService ia;
    private final TransactionOperations tx;
    private final Clock clock;

    @Autowired
    public SancoesApplicationService(SancoesPort port, FonteSancoesPort fonte, StoragePort storage,
            ComplianceAiService ia, TransactionOperations tx) {
        this(port, fonte, storage, ia, tx, Clock.system(FUSO));
    }

    public SancoesApplicationService(SancoesPort port, FonteSancoesPort fonte, StoragePort storage,
            ComplianceAiService ia, TransactionOperations tx, Clock clock) {
        this.port = port;
        this.fonte = fonte;
        this.storage = storage;
        this.ia = ia;
        this.tx = tx;
        this.clock = clock;
    }

    public record Kpis(long entidadesMonitoradas, long matchesEncontrados, long listasAtivas, Instant ultimaVerificacao,
            String semDadosMotivo) {
    }

    public record Filtro(String q, UUID listaId, String status, String tipoEntidade) {
    }

    public record Pagina(List<Verificacao> itens, long total, int page, int size, String naoConfigurado) {
    }

    public record EntidadeEntrada(String nome, String documento, String pais, String tipo) {
    }

    public record ListaEntrada(String codigo, String nome, String origem, String fonteUrl, Boolean ativa,
            Long version) {
    }

    public record Importacao(int importadas, int rejeitadas, List<ImportadorSancoes.LinhaRejeitada> linhasRejeitadas,
            int duplicadasFundidas, boolean aplicada) {
    }

    public record Detalhe(Verificacao verificacao, List<SancoesPort.Evento> historico) {
    }

    // ------------------------------------------------------------ consultas

    @Override
    public Indicadores indicadores() {
        UUID org = org();
        Kpis k = kpis();
        long confirmadas = tx.execute(s -> port.verificacoesRecentes(org).stream()
                .filter(v -> "MATCH_CONFIRMADO".equals(v.status())).map(SancoesApplicationService::chave).distinct()
                .count());
        return new Indicadores(k.entidadesMonitoradas(), k.matchesEncontrados(), confirmadas, k.listasAtivas(),
                k.ultimaVerificacao() == null ? null : k.ultimaVerificacao().atZone(FUSO).toOffsetDateTime());
    }

    public Kpis kpis() {
        UUID org = org();
        return tx.execute(s -> {
            long ativas = port.listas(org).stream().filter(Lista::ativa).count();
            List<Verificacao> recentes = port.verificacoesRecentes(org);
            long entidades = recentes.stream().map(SancoesApplicationService::chave).distinct().count();
            long matches = recentes.stream().filter(v -> STATUS_MATCH.contains(v.status())).count();
            Instant ultima = recentes.stream().map(Verificacao::verificadoEm).max(Instant::compareTo).orElse(null);
            return new Kpis(entidades, matches, ativas, ultima, ativas == 0 ? MOTIVO_NAO_CONFIGURADO : null);
        });
    }

    public Pagina listar(Filtro f, Integer page, Integer size) {
        UUID org = org();
        int sz = size == null || size <= 0 ? PAGINA_PADRAO : Math.min(size, PAGINA_MAX);
        int p = page == null || page < 0 ? 0 : page;
        return tx.execute(s -> {
            boolean semLista = port.listas(org).stream().noneMatch(Lista::ativa);
            List<Verificacao> todas = filtrar(port.verificacoesRecentes(org), f);
            return new Pagina(todas.stream().skip((long) p * sz).limit(sz).toList(), todas.size(), p, sz,
                    semLista ? MOTIVO_NAO_CONFIGURADO : null);
        });
    }

    public List<Verificacao> todas(Filtro f) {
        UUID org = org();
        return tx.execute(s -> filtrar(port.verificacoesRecentes(org), f));
    }

    public Detalhe detalhe(UUID id) {
        UUID org = org();
        return tx.execute(s -> new Detalhe(exigirVerificacao(org, id), port.historicoVerificacao(org, id)));
    }

    public List<Lista> listas() {
        UUID org = org();
        return tx.execute(s -> port.listas(org));
    }

    public List<SancoesPort.Evento> historicoLista(UUID listaId) {
        UUID org = org();
        return tx.execute(s -> {
            exigirLista(org, listaId);
            return port.historicoLista(org, listaId);
        });
    }

    // ------------------------------------------------------------ verificacoes

    /** Nova Verificacao (Requisito 11): executa o Motor_Correspondencia nas listas ativas e grava o resultado. */
    public List<Verificacao> novaVerificacao(EntidadeEntrada e) {
        return verificar(e, null);
    }

    /** Usado pelo Motor_Screening quando o tipo e SANCOES; {@code screeningId} vincula as verificacoes. */
    public List<Verificacao> verificar(EntidadeEntrada e, UUID screeningId) {
        UUID org = org();
        UUID usuario = usuario();
        EntidadeEntrada ent = validarEntidade(e);
        return tx.execute(s -> {
            List<Entrada> entradas = port.entradasAtivas(org);
            if (port.listas(org).stream().noneMatch(Lista::ativa)) {
                throw ComplianceException.unprocessable("NOT_CONFIGURED", MOTIVO_NAO_CONFIGURADO);
            }
            List<EntradaPersistida> persistidas = new ArrayList<>();
            for (int i = 0; i < entradas.size(); i++) {
                persistidas.add(new EntradaPersistida(i, entradas.get(i).entrada()));
            }
            String nomeNorm = MotorCorrespondencia.normalizar(ent.nome());
            String doc = ent.documento() == null ? null : ent.documento().replaceAll("[^A-Za-z0-9]", "");
            List<DecisaoAnterior> decisoes = new ArrayList<>();
            for (SancoesPort.Decisao d : port.decisoesFalsoPositivo(org, nomeNorm, doc)) {
                for (int i = 0; i < entradas.size(); i++) {
                    Entrada en = entradas.get(i);
                    if (en.id().equals(d.entradaId()) && !en.atualizadaEm().isAfter(d.decididoEm())) {
                        decisoes.add(new DecisaoAnterior(i, StatusVerificacaoSancao.FALSO_POSITIVO, en.entrada()));
                    }
                }
            }
            List<Resultado> rs = MotorCorrespondencia.verificar(new EntidadeVerificada(ent.nome(), ent.documento()),
                    persistidas, LIMIAR_PADRAO, decisoes);
            List<UUID> ids = new ArrayList<>();
            for (Resultado r : rs) {
                Entrada en = r.entradaId() == null ? null : entradas.get(r.entradaId().intValue());
                ids.add(port.inserirVerificacao(org, new NovaVerificacao(ent.nome(), ent.documento(), ent.pais(),
                        ent.tipo(), en == null ? null : en.listaId(), en == null ? null : en.id(), screeningId,
                        r.similaridade(), r.status().name()), usuario));
            }
            if (!ids.isEmpty()) {
                port.registrarEvento(org, null, ids.get(0), "Verifica\u00e7\u00e3o", "EIP", entradas.size(), null,
                        "{\"resultados\":" + rs.size() + "}", usuario);
            }
            return ids.stream().map(id -> port.verificacao(org, id).orElseThrow()).toList();
        });
    }

    public List<Verificacao> reverificar(UUID id) {
        UUID org = org();
        Verificacao v = tx.execute(s -> exigirVerificacao(org, id));
        return verificar(new EntidadeEntrada(v.entidadeNome(), v.entidadeDocumento(), v.entidadePais(),
                v.entidadeTipo()), v.screeningId());
    }

    /** Decisao do analista sobre um match (MATCH_CONFIRMADO, FALSO_POSITIVO ou EM_ANALISE), com justificativa. */
    public Verificacao decidir(UUID id, String status, String justificativa, Long version) {
        UUID org = org();
        UUID usuario = usuario();
        if (!List.of("MATCH_CONFIRMADO", "FALSO_POSITIVO", "EM_ANALISE").contains(status)) {
            throw ComplianceException.unprocessable("VALIDATION_ERROR", "status", "Decis\u00e3o inv\u00e1lida");
        }
        String j = justificativa == null ? "" : justificativa.trim();
        if (j.length() < 20) {
            throw ComplianceException.unprocessable("VALIDATION_ERROR", "justification",
                    "Informe ao menos 20 caracteres");
        }
        if (version == null) {
            throw ComplianceException.unprocessable("VALIDATION_ERROR", "version", "Campo obrigat\u00f3rio");
        }
        return tx.execute(s -> {
            Verificacao v = exigirVerificacao(org, id);
            if (v.entradaId() == null) {
                throw ComplianceException.conflict("NO_MATCH", "Verifica\u00e7\u00e3o sem correspond\u00eancia n\u00e3o admite decis\u00e3o");
            }
            if (!port.decidir(org, id, status, j, usuario, version)) {
                throw ComplianceException.conflict("CONCURRENT_MODIFICATION", RegulamentacaoApplicationService.MSG_VERSAO);
            }
            port.registrarEvento(org, v.listaId(), id, "Decis\u00e3o do analista", "EIP", null, null,
                    "{\"de\":\"" + v.status() + "\",\"para\":\"" + status + "\"}", usuario);
            return port.verificacao(org, id).orElseThrow();
        });
    }

    // ------------------------------------------------------------ listas

    public Lista criarLista(ListaEntrada in) {
        UUID org = org();
        UUID usuario = usuario();
        List<FieldIssue> erros = new ArrayList<>();
        String codigo = in == null ? null : in.codigo();
        if (codigo == null || !List.of("OFAC_SDN", "UE", "ONU", "UK", "OUTRA").contains(codigo)) {
            erros.add(new FieldIssue("codigo", "Lista inv\u00e1lida"));
        }
        String nome = in == null || in.nome() == null ? "" : in.nome().trim();
        if (nome.isEmpty()) {
            erros.add(new FieldIssue("nome", "Campo obrigat\u00f3rio"));
        }
        String origem = in == null ? null : in.origem();
        try {
            OrigemLista.valueOf(origem == null ? "" : origem);
        } catch (IllegalArgumentException ex) {
            erros.add(new FieldIssue("origem", "Origem inv\u00e1lida"));
        }
        String url = in == null ? null : blank(in.fonteUrl());
        if ("FONTE_OFICIAL".equals(origem) && url == null) {
            erros.add(new FieldIssue("fonteUrl", "Informe a URL da fonte oficial"));
        }
        if (!erros.isEmpty()) {
            throw ComplianceException.unprocessable("VALIDATION_ERROR", "Dados inv\u00e1lidos.", erros);
        }
        UUID id = UUID.randomUUID();
        return tx.execute(s -> {
            if (port.listaExiste(org, codigo, nome, null)) {
                throw ComplianceException.conflict("DUPLICATE_LIST", "Lista j\u00e1 cadastrada");
            }
            port.inserirLista(org, id, codigo, nome, origem, url, in.ativa() == null || in.ativa(), usuario);
            port.registrarEvento(org, id, null, "Cadastro da lista", origem, 0, null, null, usuario);
            return port.lista(org, id).orElseThrow();
        });
    }

    public Lista atualizarLista(UUID id, ListaEntrada in) {
        UUID org = org();
        UUID usuario = usuario();
        if (in == null || in.version() == null) {
            throw ComplianceException.unprocessable("VALIDATION_ERROR", "version", "Campo obrigat\u00f3rio");
        }
        return tx.execute(s -> {
            Lista l = exigirLista(org, id);
            String nome = blank(in.nome()) == null ? l.nome() : in.nome().trim();
            boolean ativa = in.ativa() == null ? l.ativa() : in.ativa();
            String url = in.fonteUrl() == null ? l.fonteUrl() : blank(in.fonteUrl());
            if (!port.atualizarLista(org, id, nome, url, ativa, in.version())) {
                throw ComplianceException.conflict("CONCURRENT_MODIFICATION", RegulamentacaoApplicationService.MSG_VERSAO);
            }
            if (ativa != l.ativa()) {
                port.registrarEvento(org, id, null, ativa ? "Lista ativada" : "Lista desativada", l.origem(),
                        (int) l.totalEntradas(), null, null, usuario);
            }
            return port.lista(org, id).orElseThrow();
        });
    }

    /**
     * Importa CSV no layout do Contrato_DTO. Com linhas rejeitadas e sem {@code confirmarParcial}, nada e gravado e
     * a resposta lista as linhas e os motivos (Requisito 10.8).
     */
    public Importacao importar(UUID listaId, String nomeArquivo, byte[] bytes, boolean confirmarParcial) {
        UUID org = org();
        if (bytes == null || bytes.length == 0) {
            throw ComplianceException.unprocessable("VALIDATION_ERROR", "file", "Arquivo ausente ou vazio.");
        }
        if (bytes.length > MAX_BYTES) {
            throw new ComplianceException("PAYLOAD_TOO_LARGE", "O arquivo excede o limite de 20 MB.", 413);
        }
        tx.executeWithoutResult(s -> exigirLista(org, listaId));
        ImportadorSancoes.Resultado r = parse(bytes);
        if (r.temRejeicoes() && !confirmarParcial) {
            return new Importacao(r.entradas().size(), r.rejeitadas().size(), r.rejeitadas(), r.duplicadasFundidas(),
                    false);
        }
        String nome = LicencaArquivoValidator.nomeSeguro(nomeArquivo == null ? "lista.csv" : nomeArquivo);
        String key = storage.buildKey(org, UUID.randomUUID(), nome);
        storage.upload(key, bytes, "text/csv");
        return gravarImportacao(org, listaId, r, key, nome, bytes, "IMPORTADA");
    }

    /** Le a lista na Fonte_Oficial_Configurada (somente GET) e importa as entradas validas. */
    public Importacao sincronizarFonte(UUID listaId) {
        UUID org = org();
        Lista l = tx.execute(s -> exigirLista(org, listaId));
        if (l.fonteUrl() == null) {
            throw ComplianceException.unprocessable("NOT_CONFIGURED", "fonteUrl", "Lista sem fonte oficial configurada");
        }
        byte[] bytes = fonte.baixar(l.fonteUrl(), MAX_BYTES);
        ImportadorSancoes.Resultado r = parse(bytes);
        String key = storage.buildKey(org, UUID.randomUUID(), "fonte-oficial.csv");
        storage.upload(key, bytes, "text/csv");
        return gravarImportacao(org, listaId, r, key, "fonte-oficial.csv", bytes, "FONTE_OFICIAL");
    }

    private Importacao gravarImportacao(UUID org, UUID listaId, ImportadorSancoes.Resultado r, String key,
            String nome, byte[] bytes, String origem) {
        UUID usuario = usuario();
        String hash = sha256(bytes);
        return tx.execute(s -> {
            int n = port.upsertEntradas(org, listaId, r.entradas());
            port.inserirArquivo(org, listaId, key, nome, "text/csv", bytes.length, hash, r.entradas().size(),
                    r.rejeitadas().size(), usuario);
            port.tocarLista(org, listaId, Instant.now(clock));
            port.registrarEvento(org, listaId, null, "Importa\u00e7\u00e3o", origem, n, hash,
                    "{\"rejeitadas\":" + r.rejeitadas().size() + "}", usuario);
            return new Importacao(n, r.rejeitadas().size(), r.rejeitadas(), r.duplicadasFundidas(), true);
        });
    }

    // ------------------------------------------------------------ IA e CSV

    public Insight resumoIa(UUID id) {
        UUID org = org();
        Detalhe d = detalhe(id);
        Verificacao v = d.verificacao();
        Map<String, Object> ind = new LinkedHashMap<>();
        ind.put("entidade", v.entidadeNome());
        ind.put("pais", v.entidadePais() == null ? "Sem informa\u00e7\u00e3o" : v.entidadePais());
        ind.put("lista", v.listaNome() == null ? "Sem correspond\u00eancia" : v.listaNome());
        ind.put("nomeNaLista", v.entradaNome() == null ? "Sem correspond\u00eancia" : v.entradaNome());
        ind.put("motivoNaLista", v.entradaMotivo() == null ? "Sem informa\u00e7\u00e3o" : v.entradaMotivo());
        ind.put("confiancaPercentual", Math.round(v.similaridade() * 100));
        ind.put("status", v.status());
        return ia.generate(org, ComplianceInsightKind.SANCAO, id, ind);
    }

    public byte[] csv(Filtro f) {
        List<List<String>> linhas = todas(f).stream().map(v -> List.of(v.entidadeNome(), nvl(v.entidadeDocumento()),
                nvl(v.entidadePais()), v.entidadeTipo(), nvl(v.listaNome()), nvl(v.entradaNome()),
                String.valueOf(Math.round(v.similaridade() * 100)), v.status(), v.verificadoEm().toString())).toList();
        return CsvCompliance.gerar(List.of("Entidade", "Documento", "Pa\u00eds", "Tipo", "Lista", "Nome na lista",
                "Confian\u00e7a (%)", "Status", "Verificado em"), linhas);
    }

    // ------------------------------------------------------------ auxiliares

    private static EntidadeEntrada validarEntidade(EntidadeEntrada e) {
        List<FieldIssue> erros = new ArrayList<>();
        String nome = e == null || e.nome() == null ? "" : e.nome().trim();
        if (nome.length() < 2) {
            erros.add(new FieldIssue("entityName", "Informe o nome da entidade"));
        }
        String tipo = e == null ? null : e.tipo();
        try {
            TipoEntidadeSancao.valueOf(tipo == null ? "" : tipo);
        } catch (IllegalArgumentException ex) {
            erros.add(new FieldIssue("entityType", "Tipo de entidade inv\u00e1lido"));
        }
        String pais = e == null ? null : blank(e.pais());
        String doc = e == null ? null : blank(e.documento());
        if (doc != null && "BR".equalsIgnoreCase(pais)) {
            String d = doc.replaceAll("\\D", "");
            boolean ok = d.length() == 11 ? com.eip.modules.compliance.domain.sancoes.DocumentoValidator.cpfValido(d)
                    : d.length() == 14 && com.eip.modules.compliance.domain.sancoes.DocumentoValidator.cnpjValido(d);
            if (!ok) {
                erros.add(new FieldIssue("taxId", d.length() == 11 ? "CPF inv\u00e1lido" : "CNPJ inv\u00e1lido"));
            }
        }
        if (!erros.isEmpty()) {
            throw ComplianceException.unprocessable("VALIDATION_ERROR", "Dados inv\u00e1lidos.", erros);
        }
        return new EntidadeEntrada(nome, doc, pais == null ? null : pais.toUpperCase(Locale.ROOT), tipo);
    }

    private static List<Verificacao> filtrar(List<Verificacao> todas, Filtro f) {
        if (f == null) {
            return todas;
        }
        String q = RegulamentacaoApplicationService.normalizar(f.q());
        String qd = q.replaceAll("\\D", "");
        return todas.stream()
                .filter(v -> q.isEmpty() || RegulamentacaoApplicationService.normalizar(v.entidadeNome()).contains(q)
                        || (!qd.isEmpty() && v.entidadeDocumento() != null
                                && v.entidadeDocumento().replaceAll("\\D", "").contains(qd)))
                .filter(v -> f.listaId() == null || f.listaId().equals(v.listaId()))
                .filter(v -> blank(f.status()) == null || f.status().equals(v.status()))
                .filter(v -> blank(f.tipoEntidade()) == null || f.tipoEntidade().equals(v.entidadeTipo()))
                .toList();
    }

    private static ImportadorSancoes.Resultado parse(byte[] bytes) {
        try {
            return ImportadorSancoes.importar(bytes);
        } catch (ArquivoSancoesInvalidoException e) {
            throw ComplianceException.unprocessable("INVALID_FILE", "file", e.getMessage());
        }
    }

    private Lista exigirLista(UUID org, UUID id) {
        return port.lista(org, id).orElseThrow(() -> ComplianceException.notFound("LIST_NOT_FOUND",
                "Lista n\u00e3o encontrada"));
    }

    private Verificacao exigirVerificacao(UUID org, UUID id) {
        return port.verificacao(org, id).orElseThrow(() -> ComplianceException.notFound("VERIFICATION_NOT_FOUND",
                "Verifica\u00e7\u00e3o n\u00e3o encontrada"));
    }

    private static String chave(Verificacao v) {
        return MotorCorrespondencia.normalizar(v.entidadeNome()) + "|" + nvl(v.entidadeDocumento()).replaceAll("\\W", "");
    }

    private static String sha256(byte[] b) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String blank(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static String nvl(String s) {
        return s == null ? "" : s;
    }

    static String texto(byte[] b) {
        return new String(b, StandardCharsets.UTF_8);
    }

    private static UUID org() {
        return OrganizationContextHolder.current().organizationId().value();
    }

    private static UUID usuario() {
        return OrganizationContextHolder.current().userId();
    }
}
