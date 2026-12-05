package com.eip.modules.compliance.application;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.eip.modules.compliance.api.ExportacaoBloqueadaPort;
import com.eip.modules.compliance.api.LicencaIndicadoresPort;
import com.eip.modules.compliance.application.LicencaFiltroMotor.Candidata;
import com.eip.modules.compliance.application.LicencaFiltroMotor.Filtro;
import com.eip.modules.compliance.application.LicencaVerificacaoService.DadosLicenca;
import com.eip.modules.compliance.application.LicencaVerificacaoService.Resultado;
import com.eip.modules.compliance.domain.model.ComplianceException;
import com.eip.modules.compliance.domain.model.ComplianceException.FieldIssue;
import com.eip.modules.compliance.domain.model.LicencaTipo;
import com.eip.modules.compliance.domain.motor.MotorCompliance;
import com.eip.modules.compliance.domain.motor.MotorCompliance.KpisLicencas;
import com.eip.modules.compliance.domain.motor.MotorCompliance.LicencaResumo;
import com.eip.modules.compliance.domain.motor.MotorCompliance.Risco;
import com.eip.modules.compliance.domain.motor.MotorCompliance.StatusLicenca;
import com.eip.modules.compliance.domain.motor.MotorCompliance.Verificacao;
import com.eip.modules.compliance.domain.port.out.LicencaGestaoPort;
import com.eip.modules.compliance.domain.port.out.LicencaGestaoPort.Gravacao;
import com.eip.modules.compliance.domain.port.out.LicencaGestaoPort.Linha;
import com.eip.modules.compliance.domain.port.out.LicencaGestaoPort.TipoOpcao;
import com.eip.modules.compliance.domain.port.out.LicencaVerificacaoPort;
import com.eip.modules.compliance.domain.port.out.LicencaVerificacaoPort.Registro;
import com.eip.modules.compliance.domain.port.out.TimelineLicencaRepositoryPort;
import com.eip.modules.compliance.api.ExportacaoLeituraPort;
import com.eip.modules.compliance.api.ExportacaoLeituraPort.Exportacao;
import com.eip.modules.compliance.api.ExportacaoLeituraPort.Item;
import com.eip.modules.reference.api.OrgaoReguladorPort;
import com.eip.modules.reference.api.OrgaoReguladorPort.Orgao;
import com.eip.platform.tenant.OrganizationContextHolder;

/**
 * Casos de uso da tela Compliance &amp; Licencas (docs/licencas-contract.md): KPIs e lista (F7, F6), cadastro e
 * edicao, renovar/suspender/cancelar, validar e detalhe. O calculo e do Motor_Compliance (puro); a data de consulta
 * vem do relogio injetado. Toda busca filtra o Tenant do contexto e responde 404 para identificador de outro Tenant.
 */
@Service
public class LicencaApplicationService implements LicencaIndicadoresPort {

    private static final ZoneId FUSO = ZoneId.of("America/Sao_Paulo");
    static final String MSG_VERSAO = "A licen\u00e7a foi alterada por outro usu\u00e1rio. Recarregue e tente novamente.";
    static final String OBRIGATORIO = "Campo obrigat\u00f3rio";
    static final String NAO_ENCONTRADO = "Registro n\u00e3o encontrado";
    public static final int TAMANHO_PADRAO = 20;
    public static final int TAMANHO_MAXIMO = 100;

    private final MotorCompliance motor = new MotorCompliance();
    private final LicencaGestaoPort gestao;
    private final LicencaVerificacaoService verificacaoService;
    private final LicencaVerificacaoPort verificacoes;
    private final TimelineLicencaRepositoryPort timeline;
    private final NumeroLicencaGenerator numeros;
    private final OrgaoReguladorPort orgaos;
    private final ExportacaoLeituraPort exportacoes;
    private final ExportacaoBloqueadaPort bloqueadas;
    private final Clock clock;

    @Autowired
    public LicencaApplicationService(LicencaGestaoPort gestao, LicencaVerificacaoService verificacaoService,
            LicencaVerificacaoPort verificacoes, TimelineLicencaRepositoryPort timeline,
            NumeroLicencaGenerator numeros, OrgaoReguladorPort orgaos, ExportacaoLeituraPort exportacoes,
            ExportacaoBloqueadaPort bloqueadas) {
        this(gestao, verificacaoService, verificacoes, timeline, numeros, orgaos, exportacoes, bloqueadas,
                Clock.system(FUSO));
    }

    public LicencaApplicationService(LicencaGestaoPort gestao, LicencaVerificacaoService verificacaoService,
            LicencaVerificacaoPort verificacoes, TimelineLicencaRepositoryPort timeline,
            NumeroLicencaGenerator numeros, OrgaoReguladorPort orgaos, ExportacaoLeituraPort exportacoes,
            ExportacaoBloqueadaPort bloqueadas, Clock clock) {
        this.gestao = gestao;
        this.verificacaoService = verificacaoService;
        this.verificacoes = verificacoes;
        this.timeline = timeline;
        this.numeros = numeros;
        this.orgaos = orgaos;
        this.exportacoes = exportacoes;
        this.bloqueadas = bloqueadas;
        this.clock = clock;
    }

    // ------------------------------------------------------------------ tipos de saida

    /** Licenca com status efetivo (F6), score persistido e risco (F9). */
    public record ItemLicenca(Linha linha, StatusLicenca efetivo, Integer score, Risco risco, Long diasParaVencer) {
    }

    public record Pagina(List<ItemLicenca> itens, int page, int size, long total) {
    }

    public record Kpis(KpisLicencas licencas, long exportacoesBloqueadas) {
    }

    /** Detalhe: a licenca recalculada e as verificacoes mais recentes por tipo. */
    public record Detalhe(ItemLicenca item, List<Registro> verificacoes) {
    }

    /** Corpo de cadastro e edicao; {@code version} so na edicao. */
    public record Entrada(String officialNumber, String licenseType, UUID companyId, UUID productId,
            String destinationCountryCode, UUID regulatoryBodyId, LocalDate issueDate, LocalDate expiryDate,
            UUID responsibleId, UUID exportId, UUID contractId, String notes, Long version) {
    }

    // ------------------------------------------------------------------ lista e KPIs

    @Transactional(readOnly = true)
    public Pagina listar(Filtro filtro, Integer page, Integer size) {
        List<ItemLicenca> todos = filtrados(filtro);
        int tam = size == null || size < 1 ? TAMANHO_PADRAO : Math.min(size, TAMANHO_MAXIMO);
        int pag = page == null || page < 0 ? 0 : page;
        long inicio = (long) pag * tam;
        List<ItemLicenca> conteudo = inicio >= todos.size() ? List.of()
                : todos.subList((int) inicio, (int) Math.min(todos.size(), inicio + tam));
        return new Pagina(List.copyOf(conteudo), pag, tam, todos.size());
    }

    /** Todas as licencas do conjunto filtrado (relatorio PDF). */
    @Transactional(readOnly = true)
    public List<ItemLicenca> listarTodos(Filtro filtro) {
        return filtrados(filtro);
    }

    @Transactional(readOnly = true)
    public Kpis kpis(Filtro filtro) {
        List<ItemLicenca> itens = filtrados(filtro);
        UUID org = org();
        Map<UUID, List<Verificacao>> recentes = gestao.verificacoesRecentes(org);
        List<LicencaResumo> resumos = new ArrayList<>();
        for (ItemLicenca i : itens) {
            resumos.add(new LicencaResumo(i.linha().id().toString(), LicencaDados.status(i.linha().status()),
                    i.linha().validade(), i.score(), recentes.getOrDefault(i.linha().id(), List.of())));
        }
        return new Kpis(motor.calcularKpis(resumos, hoje()), bloqueadas.contarBloqueadas());
    }

    /** KPIs do dashboard principal (sem filtros). */
    @Override
    @Transactional(readOnly = true)
    public Indicadores indicadores() {
        Kpis k = kpis(Filtro.vazio());
        KpisLicencas l = k.licencas();
        BigDecimal media = l.scoreComplianceMedio().semDados() ? null : l.scoreComplianceMedio().valor();
        return new Indicadores(l.total(), l.ativas(), l.vencidas(), l.vencendo30Dias(), l.naoConformidades(), media);
    }

    private List<ItemLicenca> filtrados(Filtro filtro) {
        Filtro f = filtro == null ? Filtro.vazio() : filtro;
        if (LicencaFiltroMotor.intervaloInvalido(f)) {
            throw ComplianceException.unprocessable("VALIDATION_ERROR", "validadeInicio",
                    LicencaFiltroMotor.MSG_INTERVALO);
        }
        LocalDate hoje = hoje();
        List<ItemLicenca> out = new ArrayList<>();
        for (Linha l : gestao.listar(org())) {
            ItemLicenca i = avaliar(l, hoje);
            if (LicencaFiltroMotor.atende(f, candidata(i))) {
                out.add(i);
            }
        }
        return out;
    }

    ItemLicenca avaliar(Linha l, LocalDate hoje) {
        StatusLicenca efetivo = motor.calcularStatusEfetivo(LicencaDados.status(l.status()), l.validade(), hoje);
        Risco risco = motor.derivarRisco(efetivo, l.score()).valor();
        Long dias = l.validade() == null ? null : ChronoUnit.DAYS.between(hoje, l.validade());
        return new ItemLicenca(l, efetivo, l.score(), risco, dias);
    }

    private static Candidata candidata(ItemLicenca i) {
        Linha l = i.linha();
        String texto = String.join(" ", nv(l.numero()), nv(l.numeroOficial()), nv(l.empresaNome()),
                nv(l.produtoNome()), nv(l.orgaoSigla()), nv(l.paisNome()), nv(l.paisDestino()));
        return new Candidata(texto, l.tipo(), i.efetivo(), l.orgaoId(), l.paisDestino(), i.risco(), l.validade());
    }

    // ------------------------------------------------------------------ detalhe

    @Transactional
    public Detalhe detalhe(UUID id) {
        UUID org = org();
        Linha l = exigir(org, id);
        return recalcular(org, usuario(), l, false);
    }

    /** Exigencias do pais e do NCM (aba Exigencias) pela mesma cobertura usada na verificacao. */
    @Transactional(readOnly = true)
    public List<com.eip.modules.customs.api.CertificadosVigentesPort.Cobertura> exigencias(UUID id) {
        UUID org = org();
        Linha l = exigir(org, id);
        return verificacaoService.calcular(org, LicencaDados.de(l), hoje()).coberturas();
    }

    /** Timeline_Licenca em ordem decrescente, 50 por pagina ({@code page} comeca em 0). */
    @Transactional(readOnly = true)
    public List<TimelineLicencaRepositoryPort.Evento> timeline(UUID id, Integer page) {
        UUID org = org();
        exigir(org, id);
        return timeline.listar(org, id, page == null || page < 0 ? 0 : page,
                TimelineLicencaRepositoryPort.TAMANHO_PAGINA);
    }

    /** Nomes dos usuarios do Tenant (id para nome), para exibir o autor dos eventos. */
    @Transactional(readOnly = true)
    public Map<UUID, String> nomesUsuarios() {
        Map<UUID, String> m = new LinkedHashMap<>();
        gestao.opcoes(org(), TipoOpcao.RESPONSAVEL).forEach(o -> m.put(o.id(), o.nome()));
        return m;
    }

    // ------------------------------------------------------------------ cadastro e edicao

    @Transactional
    public Detalhe criar(Entrada in) {
        UUID org = org();
        UUID usuario = usuario();
        LocalDate hoje = hoje();
        Contexto ctx = validar(org, in, null);
        String numero = numeros.gerar(org);
        UUID id = UUID.randomUUID();
        String status = in.issueDate().isAfter(hoje) ? StatusLicenca.PENDENTE.name() : StatusLicenca.ATIVA.name();
        gestao.inserir(org, id, gravacao(in, ctx, numero, numero, status, in.notes()), usuario);
        timeline.registrar(org, id, usuario, "Cadastro da Licen\u00e7a", TimelineLicencaRepositoryPort.ORIGEM_EIP,
                Map.of("numero", numero));
        return recalcular(org, usuario, exigir(org, id), true);
    }

    @Transactional
    public Detalhe atualizar(UUID id, Entrada in) {
        UUID org = org();
        UUID usuario = usuario();
        Linha atual = exigir(org, id);
        if (StatusLicenca.CANCELADA == LicencaDados.status(atual.status())) {
            throw ComplianceException.conflict("LICENCA_CANCELADA", "Licen\u00e7a cancelada n\u00e3o pode ser editada.");
        }
        if (in.version() == null) {
            throw ComplianceException.unprocessable("VALIDATION_ERROR", "version", OBRIGATORIO);
        }
        Contexto ctx = validar(org, in, id);
        if (!gestao.atualizar(org, id, gravacao(in, ctx, atual.numero(), atual.numero(), atual.status(), in.notes()),
                in.version(), usuario)) {
            throw ComplianceException.conflict("CONCURRENT_MODIFICATION", MSG_VERSAO);
        }
        timeline.registrar(org, id, usuario, "Edi\u00e7\u00e3o da Licen\u00e7a",
                TimelineLicencaRepositoryPort.ORIGEM_EIP, Map.of());
        return recalcular(org, usuario, exigir(org, id), true);
    }

    // ------------------------------------------------------------------ renovar, suspender, cancelar

    @Transactional
    public Detalhe renovar(UUID id, LocalDate novaValidade) {
        UUID org = org();
        UUID usuario = usuario();
        Linha l = exigir(org, id);
        StatusLicenca persistido = LicencaDados.status(l.status());
        if (persistido == StatusLicenca.CANCELADA) {
            throw ComplianceException.conflict("LICENCA_CANCELADA", "Licen\u00e7a cancelada n\u00e3o pode ser renovada.");
        }
        if (novaValidade == null) {
            throw ComplianceException.unprocessable("VALIDATION_ERROR", "expiryDate", OBRIGATORIO);
        }
        LocalDate base = l.validade();
        if (base != null && !novaValidade.isAfter(base) || base == null && !novaValidade.isAfter(hoje())) {
            throw ComplianceException.unprocessable("VALIDATION_ERROR", "expiryDate",
                    "A nova validade deve ser posterior \u00e0 validade atual");
        }
        String novoStatus = persistido == StatusLicenca.SUSPENSA ? persistido.name() : StatusLicenca.ATIVA.name();
        mudarCiclo(org, usuario, l, novoStatus, novaValidade, l.observacoes());
        timeline.registrar(org, id, usuario, "Renova\u00e7\u00e3o da Licen\u00e7a",
                TimelineLicencaRepositoryPort.ORIGEM_EIP, detalhesRenovacao(l.validade(), novaValidade));
        return recalcular(org, usuario, exigir(org, id), true);
    }

    @Transactional
    public Detalhe suspender(UUID id, String motivo) {
        return encerrarCiclo(id, motivo, StatusLicenca.SUSPENSA, "Suspens\u00e3o da Licen\u00e7a");
    }

    @Transactional
    public Detalhe cancelar(UUID id, String motivo) {
        return encerrarCiclo(id, motivo, StatusLicenca.CANCELADA, "Cancelamento da Licen\u00e7a");
    }

    private Detalhe encerrarCiclo(UUID id, String motivo, StatusLicenca destino, String evento) {
        UUID org = org();
        UUID usuario = usuario();
        Linha l = exigir(org, id);
        if (motivo == null || motivo.isBlank()) {
            throw ComplianceException.unprocessable("VALIDATION_ERROR", "motivo", "Motivo obrigat\u00f3rio");
        }
        if (LicencaDados.status(l.status()) == StatusLicenca.CANCELADA) {
            throw ComplianceException.conflict("LICENCA_CANCELADA", "Licen\u00e7a j\u00e1 cancelada.");
        }
        String obs = (l.observacoes() == null || l.observacoes().isBlank() ? "" : l.observacoes() + "\n")
                + evento + ": " + motivo.trim();
        mudarCiclo(org, usuario, l, destino.name(), null, obs);
        timeline.registrar(org, id, usuario, evento, TimelineLicencaRepositoryPort.ORIGEM_EIP,
                Map.of("motivo", motivo.trim()));
        return recalcular(org, usuario, exigir(org, id), true);
    }

    private void mudarCiclo(UUID org, UUID usuario, Linha l, String status, LocalDate validade, String obs) {
        if (!gestao.atualizarCicloDeVida(org, l.id(), status, validade, obs, l.version(), usuario)) {
            throw ComplianceException.conflict("CONCURRENT_MODIFICATION", MSG_VERSAO);
        }
    }

    private static Map<String, Object> detalhesRenovacao(LocalDate de, LocalDate para) {
        Map<String, Object> m = new LinkedHashMap<>();
        if (de != null) {
            m.put("validadeAnterior", de.toString());
        }
        m.put("novaValidade", para.toString());
        return m;
    }

    // ------------------------------------------------------------------ validar

    /** Executa as verificacoes, persiste o resultado e devolve as mais recentes por tipo. */
    @Transactional
    public Detalhe validar(UUID id) {
        UUID org = org();
        UUID usuario = usuario();
        Linha l = exigir(org, id);
        Detalhe d = recalcular(org, usuario, l, true);
        timeline.registrar(org, id, usuario, "Valida\u00e7\u00e3o executada", TimelineLicencaRepositoryPort.ORIGEM_EIP,
                Map.of("score", d.item().score() == null ? "Sem dados" : String.valueOf(d.item().score())));
        return d;
    }

    /**
     * Recalcula as verificacoes (Formula F10): grava novas linhas somente quando algo mudou (ou com
     * {@code forcar}) e atualiza score, risco e data do calculo.
     */
    private Detalhe recalcular(UUID org, UUID usuario, Linha l, boolean forcar) {
        LocalDate hoje = hoje();
        DadosLicenca dados = LicencaDados.de(l);
        Resultado r = verificacaoService.calcular(org, dados, hoje);
        Map<com.eip.modules.compliance.domain.model.VerificacaoTipo, Registro> ult =
                verificacoes.ultimasPorTipo(org, l.id());
        boolean mudou = forcar || ult.size() < r.verificacoes().size() || mudouAlguma(ult, r.verificacoes());
        Integer score = r.score().valor();
        String risco = r.risco().valor() == null ? null : r.risco().valor().name();
        Linha atual = l;
        if (mudou) {
            verificacaoService.executarEPersistir(org, usuario, dados, hoje);
        }
        if (mudou || !Objects.equals(l.score(), score) || !Objects.equals(l.risco(), risco)) {
            gestao.gravarScore(org, l.id(), score, risco, Instant.now(clock));
            atual = exigir(org, l.id());
        }
        List<Registro> regs = new ArrayList<>(verificacoes.ultimasPorTipo(org, l.id()).values());
        return new Detalhe(avaliar(atual, hoje), List.copyOf(regs));
    }

    private static boolean mudouAlguma(Map<com.eip.modules.compliance.domain.model.VerificacaoTipo, Registro> ult,
            List<Verificacao> novas) {
        for (Verificacao v : novas) {
            Registro a = ult.get(com.eip.modules.compliance.domain.model.VerificacaoTipo.valueOf(v.tipo().name()));
            if (a == null || !a.status().name().equals(v.status().name()) || a.aplicavel() != v.aplicavel()) {
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------ validacao do cadastro

    private record Contexto(Orgao orgao, String codigoProduto) {
    }

    private Contexto validar(UUID org, Entrada in, UUID idAtual) {
        List<FieldIssue> erros = new ArrayList<>();
        LicencaTipo tipo = null;
        if (in.licenseType() == null || in.licenseType().isBlank()) {
            erros.add(new FieldIssue("licenseType", OBRIGATORIO));
        } else {
            try {
                tipo = LicencaTipo.valueOf(in.licenseType());
            } catch (IllegalArgumentException e) {
                erros.add(new FieldIssue("licenseType", "Tipo inv\u00e1lido"));
            }
        }
        exigirId(erros, "companyId", in.companyId(), TipoOpcao.EMPRESA, org);
        exigirId(erros, "productId", in.productId(), TipoOpcao.PRODUTO, org);
        if (in.responsibleId() != null && !gestao.existe(org, TipoOpcao.RESPONSAVEL, in.responsibleId())) {
            erros.add(new FieldIssue("responsibleId", NAO_ENCONTRADO));
        }
        String pais = in.destinationCountryCode() == null ? "" : in.destinationCountryCode().trim();
        if (pais.isEmpty()) {
            erros.add(new FieldIssue("destinationCountryCode", OBRIGATORIO));
        } else if (!pais.matches("[A-Za-z]{2}")) {
            erros.add(new FieldIssue("destinationCountryCode", "Pa\u00eds inv\u00e1lido"));
        }
        Orgao orgao = null;
        if (in.regulatoryBodyId() == null) {
            erros.add(new FieldIssue("regulatoryBodyId", OBRIGATORIO));
        } else {
            orgao = orgaos.porId(org, in.regulatoryBodyId()).orElse(null);
            if (orgao == null) {
                erros.add(new FieldIssue("regulatoryBodyId", NAO_ENCONTRADO));
            }
        }
        if (in.issueDate() == null) {
            erros.add(new FieldIssue("issueDate", OBRIGATORIO));
        }
        if (in.expiryDate() == null) {
            erros.add(new FieldIssue("expiryDate", OBRIGATORIO));
        } else if (in.issueDate() != null && in.expiryDate().isBefore(in.issueDate())) {
            erros.add(new FieldIssue("expiryDate", "Validade deve ser maior ou igual \u00e0 emiss\u00e3o"));
        }
        validarExportacao(org, in, pais, erros);
        String codigo = null;
        if (in.productId() != null) {
            codigo = gestao.produto(org, in.productId()).map(p -> p.ncm()).orElse(null);
        }
        if (!erros.isEmpty()) {
            throw ComplianceException.unprocessable("VALIDATION_ERROR", "Dados inv\u00e1lidos.", erros);
        }
        if (tipo == null) {
            throw new IllegalStateException("tipo validado");
        }
        String oficial = in.officialNumber() == null || in.officialNumber().isBlank() ? null
                : in.officialNumber().trim();
        if (oficial != null && gestao.numeroOficialExiste(org, orgao.id(), oficial, idAtual)) {
            throw ComplianceException.conflict("DUPLICATE_OFFICIAL_NUMBER",
                    "J\u00e1 existe licen\u00e7a com este n\u00famero oficial para o \u00f3rg\u00e3o.");
        }
        return new Contexto(orgao, codigo);
    }

    private void exigirId(List<FieldIssue> erros, String campo, UUID valor, TipoOpcao tipo, UUID org) {
        if (valor == null) {
            erros.add(new FieldIssue(campo, OBRIGATORIO));
        } else if (!gestao.existe(org, tipo, valor)) {
            erros.add(new FieldIssue(campo, NAO_ENCONTRADO));
        }
    }

    /** Campos vindos da exportacao vinculada: 422 em divergencia de pais ou produto. */
    private void validarExportacao(UUID org, Entrada in, String pais, List<FieldIssue> erros) {
        if (in.exportId() == null) {
            return;
        }
        Exportacao e = exportacoes.porId(org, in.exportId()).orElse(null);
        if (e == null) {
            erros.add(new FieldIssue("exportId", NAO_ENCONTRADO));
            return;
        }
        String ep = e.paisDestino() == null ? "" : e.paisDestino().trim();
        if (ep.length() == 2 && pais.length() == 2 && !ep.equalsIgnoreCase(pais)) {
            erros.add(new FieldIssue("destinationCountryCode", "Diverge do pa\u00eds de destino da exporta\u00e7\u00e3o"));
        }
        List<Item> itens = e.itens() == null ? List.of() : e.itens();
        if (in.productId() != null && !itens.isEmpty()
                && itens.stream().noneMatch(i -> in.productId().equals(i.produtoId()))) {
            erros.add(new FieldIssue("productId", "Produto n\u00e3o consta na exporta\u00e7\u00e3o vinculada"));
        }
    }

    private static Gravacao gravacao(Entrada in, Contexto ctx, String nome, String numero, String status,
            String notas) {
        String oficial = in.officialNumber() == null || in.officialNumber().isBlank() ? null
                : in.officialNumber().trim();
        return new Gravacao(nome, numero, oficial, in.licenseType(), status, in.companyId(), in.productId(),
                ctx.codigoProduto(), in.destinationCountryCode().trim().toUpperCase(java.util.Locale.ROOT),
                ctx.orgao().id(), ctx.orgao().sigla(), in.responsibleId(), in.exportId(), in.contractId(), notas,
                in.issueDate(), in.expiryDate());
    }

    // ------------------------------------------------------------------ utilitarios

    /** Combos da tela (empresa, produto, exportacao, responsavel). */
    @Transactional(readOnly = true)
    public List<LicencaGestaoPort.Opcao> opcoes(TipoOpcao tipo) {
        return gestao.opcoes(org(), tipo);
    }

    Linha exigir(UUID org, UUID id) {
        return gestao.porId(org, id).orElseThrow(
                () -> ComplianceException.notFound("NOT_FOUND", "Licen\u00e7a n\u00e3o encontrada: " + id));
    }

    private LocalDate hoje() {
        return LocalDate.now(clock);
    }

    private static UUID org() {
        return OrganizationContextHolder.current().organizationId().value();
    }

    private static UUID usuario() {
        return OrganizationContextHolder.current().userId();
    }

    private static String nv(String s) {
        return s == null ? "" : s;
    }

    /** Status que impedem a exportacao (F12); exposto para o relatorio e testes. */
    public static final Set<StatusLicenca> IMPEDITIVOS =
            Set.of(StatusLicenca.VENCIDA, StatusLicenca.SUSPENSA, StatusLicenca.CANCELADA);
}
