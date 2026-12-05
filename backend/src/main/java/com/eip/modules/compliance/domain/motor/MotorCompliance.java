package com.eip.modules.compliance.domain.motor;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Motor_Compliance: pure, deterministic compliance functions (Formulas F6 to F9 and F12). No
 * I/O, no clock, no AI: the query date {@code hoje} is always a parameter and every input is an
 * immutable value loaded by the application layer. Not a Spring bean on purpose (the domain
 * stays framework free); application services instantiate it.
 *
 * <p>The vocabularies below are the engine's own: adapters map the persisted values onto them.
 */
public final class MotorCompliance {

    /** Days ahead of the query date counted as "expiring soon" in the KPIs. */
    public static final int JANELA_VENCIMENTO_DIAS = 30;

    // ------------------------------------------------------------ Vocabulary

    /** License status (Requirement 11.12). */
    public enum StatusLicenca {
        ATIVA, PENDENTE, EM_RENOVACAO, SUSPENSA, VENCIDA, CANCELADA
    }

    /** Verification kinds with the weights of Formula F8. */
    public enum TipoVerificacao {
        DOCUMENTACAO(15), VALIDADE(25), DADOS_OBRIGATORIOS(15), EXIGENCIAS_PAIS(25), RESTRICOES(15),
        STATUS_OFICIAL(5);

        private final int peso;

        TipoVerificacao(int peso) {
            this.peso = peso;
        }

        public int peso() {
            return peso;
        }
    }

    /** Verification result; the value is the risk score (Requirement 16.6). */
    public enum StatusVerificacao {
        CONFORME(0), EM_ANALISE(40), PENDENTE(50), NAO_CONFORME(100);

        private final int pontuacaoRisco;

        StatusVerificacao(int pontuacaoRisco) {
            this.pontuacaoRisco = pontuacaoRisco;
        }

        public int pontuacaoRisco() {
            return pontuacaoRisco;
        }
    }

    /** Risk band (Formula F9). */
    public enum Risco {
        MUITO_BAIXO, BAIXO, MEDIO, ALTO, CRITICO
    }

    public enum TipoRestricao {
        EMBARGO, PROIBICAO, RESTRICAO_PARCIAL, OUTRA
    }

    public enum Severidade {
        BAIXA, MEDIA, ALTA, CRITICA
    }

    /** Rule that blocks an export (Formula F12). */
    public enum RegraBloqueio {
        RESTRICAO, LICENCA, CERTIFICADO
    }

    // ---------------------------------------------------------------- Inputs

    /** Mandatory country/NCM requirement with its linked valid certificate flag. */
    public record ExigenciaPais(String id, boolean obrigatorio, boolean certificadoVigente) {
    }

    /**
     * Regulatory restriction already filtered for the country and product; it is in force on
     * {@code hoje} when {@code vigenteDesde <= hoje} and ({@code vigenteAte} is null or
     * {@code hoje <= vigenteAte}). A null start counts as already started.
     */
    public record RestricaoRegulatoria(
            String id, TipoRestricao tipo, Severidade severidade, LocalDate vigenteDesde, LocalDate vigenteAte) {
    }

    /** License data and the loaded inputs of its verifications. */
    public record EntradaLicenca(
            String id, StatusLicenca statusPersistido, LocalDate emissao, LocalDate validade,
            String empresa, String produto, String pais, String orgao,
            int documentosAnexados, List<ExigenciaPais> exigencias, List<RestricaoRegulatoria> restricoes,
            boolean orgaoComIntegracao, String statusOficial) {
    }

    /** Source record of a verification result, for the screen to open. */
    public record Origem(String kind, String id) {
    }

    /** One verification. A non-applicable verification is left out of the score. */
    public record Verificacao(
            TipoVerificacao tipo, StatusVerificacao status, boolean aplicavel, int pontuacaoRisco,
            List<Origem> origens) {

        public Verificacao(TipoVerificacao tipo, StatusVerificacao status, boolean aplicavel, List<Origem> origens) {
            this(tipo, status, aplicavel, status.pontuacaoRisco(), List.copyOf(origens));
        }
    }

    /** License summary used by the KPIs; {@code verificacoesRecentes} = latest per verification kind. */
    public record LicencaResumo(
            String id, StatusLicenca statusPersistido, LocalDate validade, Integer score,
            List<Verificacao> verificacoesRecentes) {
    }

    /** License KPIs (Formula F7); {@code porStatus} sums to {@code total}. */
    public record KpisLicencas(
            long total, long ativas, long vencidas, long vencendo30Dias, long naoConformidades,
            Indicador<BigDecimal> scoreComplianceMedio, Map<StatusLicenca, Long> porStatus) {
    }

    /** Result with Sem_Dados made explicit, like the Motor_Indicadores. */
    public record Indicador<T>(T valor, boolean semDados, String motivo) {

        public static <T> Indicador<T> de(T valor) {
            return new Indicador<>(valor, false, null);
        }

        public static <T> Indicador<T> semDados(String motivo) {
            return new Indicador<>(null, true, motivo);
        }
    }

    /**
     * Export under validation. {@code restricoes} are those of the destination country and
     * product, {@code exigencias} those of the country and NCM (with the certificate linked to
     * the export), {@code dueConforme} is null when there is no DU-E status to evaluate.
     */
    public record EntradaExportacao(
            String id, List<EntradaLicenca> licencasVinculadas, List<ExigenciaPais> exigencias,
            List<RestricaoRegulatoria> restricoes, Boolean dueConforme) {
    }

    public record MotivoBloqueio(RegraBloqueio regra, String descricao, String sourceKind, String sourceId) {
    }

    public record ClassificacaoBloqueio(boolean bloqueada, List<MotivoBloqueio> motivos) {
    }

    public record Issue(String tipo, String descricao, String sourceKind, String sourceId) {
    }

    /** Export validation; {@code score} is Sem_Dados without applicable verification. */
    public record ResultadoValidacaoExportacao(
            Indicador<Integer> score, List<Issue> issues, boolean canProceed, ClassificacaoBloqueio bloqueio) {
    }

    private static final Set<StatusLicenca> VENCIVEIS =
            Set.of(StatusLicenca.ATIVA, StatusLicenca.PENDENTE, StatusLicenca.EM_RENOVACAO);
    private static final Set<StatusLicenca> IMPEDITIVOS =
            Set.of(StatusLicenca.VENCIDA, StatusLicenca.SUSPENSA, StatusLicenca.CANCELADA);

    /** Official status texts compatible with each license status (Formula F8, normalized). */
    private static final Map<StatusLicenca, Set<String>> STATUS_OFICIAL_COMPATIVEL = new EnumMap<>(StatusLicenca.class);

    static {
        STATUS_OFICIAL_COMPATIVEL.put(StatusLicenca.ATIVA, Set.of("vigente", "ativo", "ativa", "deferido", "deferida"));
        STATUS_OFICIAL_COMPATIVEL.put(StatusLicenca.PENDENTE, Set.of("pendente", "em analise"));
        STATUS_OFICIAL_COMPATIVEL.put(StatusLicenca.EM_RENOVACAO,
                Set.of("em renovacao", "vigente", "ativo", "ativa", "deferido", "deferida"));
        STATUS_OFICIAL_COMPATIVEL.put(StatusLicenca.SUSPENSA, Set.of("suspenso", "suspensa"));
        STATUS_OFICIAL_COMPATIVEL.put(StatusLicenca.VENCIDA, Set.of("vencido", "vencida", "expirado", "expirada"));
        STATUS_OFICIAL_COMPATIVEL.put(StatusLicenca.CANCELADA, Set.of("cancelado", "cancelada"));
    }

    // ------------------------------------------------------------- F6 status

    /**
     * Formula F6: VENCIDA when the persisted status is ATIVA, PENDENTE or EM_RENOVACAO and the
     * validity is before {@code hoje}; otherwise the persisted status.
     */
    public StatusLicenca calcularStatusEfetivo(StatusLicenca statusPersistido, LocalDate validade, LocalDate hoje) {
        if (statusPersistido != null && VENCIVEIS.contains(statusPersistido)
                && validade != null && hoje != null && validade.isBefore(hoje)) {
            return StatusLicenca.VENCIDA;
        }
        return statusPersistido;
    }

    // ----------------------------------------------------- F8 verifications

    /**
     * Formula F8: runs the six verifications of a license, in {@link TipoVerificacao} order.
     * VALIDADE is CONFORME only when {@code validade > hoje} (Ponto de atenção A3). Failed rules
     * are NAO_CONFORME; STATUS_OFICIAL is PENDENTE and not applicable without integration or
     * without a read official status.
     */
    public List<Verificacao> executarVerificacoes(EntradaLicenca e, LocalDate hoje) {
        List<Verificacao> r = new ArrayList<>();
        Origem lic = new Origem("LICENCA", e.id());

        r.add(new Verificacao(TipoVerificacao.DOCUMENTACAO,
                e.documentosAnexados() > 0 ? StatusVerificacao.CONFORME : StatusVerificacao.NAO_CONFORME,
                true, List.of(lic)));

        boolean valida = e.validade() != null && hoje != null && e.validade().isAfter(hoje);
        r.add(new Verificacao(TipoVerificacao.VALIDADE,
                valida ? StatusVerificacao.CONFORME : StatusVerificacao.NAO_CONFORME, true, List.of(lic)));

        boolean completos = preenchido(e.empresa()) && preenchido(e.produto()) && preenchido(e.pais())
                && preenchido(e.orgao()) && e.emissao() != null && e.validade() != null;
        r.add(new Verificacao(TipoVerificacao.DADOS_OBRIGATORIOS,
                completos ? StatusVerificacao.CONFORME : StatusVerificacao.NAO_CONFORME, true, List.of(lic)));

        r.add(verificarExigencias(e.exigencias()));
        r.add(verificarRestricoes(e.restricoes(), hoje));

        boolean temStatus = e.orgaoComIntegracao() && preenchido(e.statusOficial());
        if (!temStatus) {
            r.add(new Verificacao(TipoVerificacao.STATUS_OFICIAL, StatusVerificacao.PENDENTE, false, List.of(lic)));
        } else {
            StatusLicenca efetivo = calcularStatusEfetivo(e.statusPersistido(), e.validade(), hoje);
            r.add(new Verificacao(TipoVerificacao.STATUS_OFICIAL,
                    statusOficialCompativel(efetivo, e.statusOficial())
                            ? StatusVerificacao.CONFORME : StatusVerificacao.NAO_CONFORME,
                    true, List.of(lic)));
        }
        return List.copyOf(r);
    }

    private Verificacao verificarExigencias(List<ExigenciaPais> exigencias) {
        List<ExigenciaPais> lista = exigencias == null ? List.of() : exigencias;
        if (lista.isEmpty()) {
            return new Verificacao(TipoVerificacao.EXIGENCIAS_PAIS, StatusVerificacao.PENDENTE, false, List.of());
        }
        List<Origem> falhas = new ArrayList<>();
        for (ExigenciaPais x : lista) {
            if (x.obrigatorio() && !x.certificadoVigente()) {
                falhas.add(new Origem("EXIGENCIA", x.id()));
            }
        }
        return falhas.isEmpty()
                ? new Verificacao(TipoVerificacao.EXIGENCIAS_PAIS, StatusVerificacao.CONFORME, true,
                        lista.stream().map(x -> new Origem("EXIGENCIA", x.id())).toList())
                : new Verificacao(TipoVerificacao.EXIGENCIAS_PAIS, StatusVerificacao.NAO_CONFORME, true, falhas);
    }

    private Verificacao verificarRestricoes(List<RestricaoRegulatoria> restricoes, LocalDate hoje) {
        List<Origem> graves = new ArrayList<>();
        if (restricoes != null) {
            for (RestricaoRegulatoria x : restricoes) {
                if (vigente(x, hoje) && (x.severidade() == Severidade.ALTA || x.severidade() == Severidade.CRITICA)) {
                    graves.add(new Origem("RESTRICAO", x.id()));
                }
            }
        }
        return new Verificacao(TipoVerificacao.RESTRICOES,
                graves.isEmpty() ? StatusVerificacao.CONFORME : StatusVerificacao.NAO_CONFORME, true, graves);
    }

    /** Compatibility of the official status text with the (effective) license status. */
    public boolean statusOficialCompativel(StatusLicenca status, String statusOficial) {
        if (status == null || !preenchido(statusOficial)) {
            return false;
        }
        return STATUS_OFICIAL_COMPATIVEL.getOrDefault(status, Set.of()).contains(normalizar(statusOficial));
    }

    // ------------------------------------------------------------- F8 score

    /**
     * Formula F8: {@code round_HALF_UP(100 x sum(weight of CONFORME and applicable) /
     * sum(weight of applicable))}; Sem_Dados without applicable verification.
     */
    public Indicador<Integer> calcularScore(Collection<Verificacao> verificacoes) {
        int aplicavel = 0;
        int conforme = 0;
        if (verificacoes != null) {
            for (Verificacao v : verificacoes) {
                if (v == null || !v.aplicavel()) {
                    continue;
                }
                aplicavel += v.tipo().peso();
                if (v.status() == StatusVerificacao.CONFORME) {
                    conforme += v.tipo().peso();
                }
            }
        }
        if (aplicavel == 0) {
            return Indicador.semDados("Sem verificação aplicável");
        }
        return Indicador.de(BigDecimal.valueOf(100L * conforme)
                .divide(BigDecimal.valueOf(aplicavel), 0, RoundingMode.HALF_UP).intValueExact());
    }

    // --------------------------------------------------------------- F9 risk

    /**
     * Formula F9: CRITICO when the effective status is VENCIDA, SUSPENSA or CANCELADA (even
     * without score); otherwise Sem_Dados without score; otherwise by band: 90-100 MUITO_BAIXO,
     * 75-89 BAIXO, 60-74 MEDIO, 40-59 ALTO, 0-39 CRITICO.
     */
    public Indicador<Risco> derivarRisco(StatusLicenca statusEfetivo, Integer score) {
        if (statusEfetivo != null && IMPEDITIVOS.contains(statusEfetivo)) {
            return Indicador.de(Risco.CRITICO);
        }
        if (score == null) {
            return Indicador.semDados("Sem score de compliance");
        }
        if (score >= 90) {
            return Indicador.de(Risco.MUITO_BAIXO);
        }
        if (score >= 75) {
            return Indicador.de(Risco.BAIXO);
        }
        if (score >= 60) {
            return Indicador.de(Risco.MEDIO);
        }
        if (score >= 40) {
            return Indicador.de(Risco.ALTO);
        }
        return Indicador.de(Risco.CRITICO);
    }

    // ---------------------------------------------------------------- F7 KPIs

    /** Formula F7 over all licenses of the tenant. */
    public KpisLicencas calcularKpis(Collection<LicencaResumo> licencas, LocalDate hoje) {
        Map<StatusLicenca, Long> porStatus = new EnumMap<>(StatusLicenca.class);
        for (StatusLicenca s : StatusLicenca.values()) {
            porStatus.put(s, 0L);
        }
        long total = 0;
        long vencendo = 0;
        long naoConformidades = 0;
        BigDecimal somaScore = BigDecimal.ZERO;
        int nScore = 0;
        if (licencas != null) {
            for (LicencaResumo l : licencas) {
                if (l == null) {
                    continue;
                }
                StatusLicenca ef = calcularStatusEfetivo(l.statusPersistido(), l.validade(), hoje);
                total++;
                if (ef != null) {
                    porStatus.merge(ef, 1L, Long::sum);
                }
                if (ef == StatusLicenca.ATIVA && l.validade() != null && hoje != null
                        && !l.validade().isBefore(hoje)
                        && !l.validade().isAfter(hoje.plusDays(JANELA_VENCIMENTO_DIAS))) {
                    vencendo++;
                }
                if (ef != StatusLicenca.CANCELADA && l.verificacoesRecentes() != null) {
                    for (Verificacao v : l.verificacoesRecentes()) {
                        if (v != null && v.status() == StatusVerificacao.NAO_CONFORME) {
                            naoConformidades++;
                        }
                    }
                }
                if ((ef == StatusLicenca.ATIVA || ef == StatusLicenca.EM_RENOVACAO) && l.score() != null) {
                    somaScore = somaScore.add(BigDecimal.valueOf(l.score()));
                    nScore++;
                }
            }
        }
        Indicador<BigDecimal> media = nScore == 0
                ? Indicador.semDados("Sem licença ativa ou em renovação com score")
                : Indicador.de(somaScore.divide(BigDecimal.valueOf(nScore), 1, RoundingMode.HALF_UP));
        return new KpisLicencas(total, porStatus.get(StatusLicenca.ATIVA), porStatus.get(StatusLicenca.VENCIDA),
                vencendo, naoConformidades, media, Map.copyOf(porStatus));
    }

    // -------------------------------------------------------------- F12 block

    /**
     * Formula F12: an export is blocked iff (1) a restriction of type EMBARGO or PROIBICAO is in
     * force, (2) a linked license has effective status VENCIDA, SUSPENSA or CANCELADA, or (3) a
     * mandatory requirement has no valid certificate linked to the export. Each reason points to
     * an input record.
     */
    public ClassificacaoBloqueio classificarBloqueio(EntradaExportacao e, LocalDate hoje) {
        List<MotivoBloqueio> motivos = new ArrayList<>();
        if (e.restricoes() != null) {
            for (RestricaoRegulatoria x : e.restricoes()) {
                if (vigente(x, hoje) && (x.tipo() == TipoRestricao.EMBARGO || x.tipo() == TipoRestricao.PROIBICAO)) {
                    motivos.add(new MotivoBloqueio(RegraBloqueio.RESTRICAO,
                            "Restrição vigente (" + x.tipo() + ")", "RESTRICAO", x.id()));
                }
            }
        }
        if (e.licencasVinculadas() != null) {
            for (EntradaLicenca l : e.licencasVinculadas()) {
                StatusLicenca ef = calcularStatusEfetivo(l.statusPersistido(), l.validade(), hoje);
                if (ef != null && IMPEDITIVOS.contains(ef)) {
                    motivos.add(new MotivoBloqueio(RegraBloqueio.LICENCA,
                            "Licença vinculada " + ef, "LICENCA", l.id()));
                }
            }
        }
        if (e.exigencias() != null) {
            for (ExigenciaPais x : e.exigencias()) {
                if (x.obrigatorio() && !x.certificadoVigente()) {
                    motivos.add(new MotivoBloqueio(RegraBloqueio.CERTIFICADO,
                            "Certificado obrigatório sem certificado vigente", "EXIGENCIA", x.id()));
                }
            }
        }
        return new ClassificacaoBloqueio(!motivos.isEmpty(), List.copyOf(motivos));
    }

    /**
     * Export validation: aggregated score (F8 weights over the linked licenses, required
     * certificates, restrictions and DU-E status), issues and {@code canProceed = !bloqueada}.
     * DOCUMENTACAO, VALIDADE and DADOS_OBRIGATORIOS are CONFORME when every linked license is
     * conforme; EXIGENCIAS_PAIS and RESTRICOES come from the export; STATUS_OFICIAL is the DU-E.
     */
    public ResultadoValidacaoExportacao validarExportacao(EntradaExportacao e, LocalDate hoje) {
        ClassificacaoBloqueio bloqueio = classificarBloqueio(e, hoje);
        List<EntradaLicenca> licencas = e.licencasVinculadas() == null ? List.of() : e.licencasVinculadas();
        Map<TipoVerificacao, List<Verificacao>> porTipo = new EnumMap<>(TipoVerificacao.class);
        List<Issue> issues = new ArrayList<>();
        for (MotivoBloqueio m : bloqueio.motivos()) {
            issues.add(new Issue(m.regra().name(), m.descricao(), m.sourceKind(), m.sourceId()));
        }
        for (EntradaLicenca l : licencas) {
            for (Verificacao v : executarVerificacoes(l, hoje)) {
                porTipo.computeIfAbsent(v.tipo(), k -> new ArrayList<>()).add(v);
                if (v.aplicavel() && v.status() != StatusVerificacao.CONFORME && licencaTipo(v.tipo())) {
                    issues.add(new Issue(v.tipo().name(), "Verificação " + v.tipo() + " " + v.status(),
                            "LICENCA", l.id()));
                }
            }
        }
        List<Verificacao> agregadas = new ArrayList<>();
        for (TipoVerificacao t : List.of(TipoVerificacao.DOCUMENTACAO, TipoVerificacao.VALIDADE,
                TipoVerificacao.DADOS_OBRIGATORIOS)) {
            List<Verificacao> vs = porTipo.getOrDefault(t, List.of());
            boolean ok = vs.stream().allMatch(v -> v.status() == StatusVerificacao.CONFORME);
            agregadas.add(new Verificacao(t, ok ? StatusVerificacao.CONFORME : StatusVerificacao.NAO_CONFORME,
                    !vs.isEmpty(), List.of()));
        }
        Verificacao exig = verificarExigencias(e.exigencias());
        agregadas.add(exig);
        Verificacao restr = verificarRestricoes(e.restricoes(), hoje);
        agregadas.add(restr);
        if (restr.status() != StatusVerificacao.CONFORME) {
            for (Origem o : restr.origens()) {
                issues.add(new Issue(TipoVerificacao.RESTRICOES.name(), "Restrição vigente de severidade alta",
                        o.kind(), o.id()));
            }
        }
        if (e.dueConforme() == null) {
            agregadas.add(new Verificacao(TipoVerificacao.STATUS_OFICIAL, StatusVerificacao.PENDENTE, false,
                    List.of()));
        } else {
            agregadas.add(new Verificacao(TipoVerificacao.STATUS_OFICIAL,
                    e.dueConforme() ? StatusVerificacao.CONFORME : StatusVerificacao.NAO_CONFORME, true,
                    List.of(new Origem("EXPORTACAO", e.id()))));
            if (!e.dueConforme()) {
                issues.add(new Issue(TipoVerificacao.STATUS_OFICIAL.name(), "Status da DU-E não conforme",
                        "EXPORTACAO", e.id()));
            }
        }
        return new ResultadoValidacaoExportacao(calcularScore(agregadas), List.copyOf(issues),
                !bloqueio.bloqueada(), bloqueio);
    }

    // ---------------------------------------------------------------- helpers

    private static boolean licencaTipo(TipoVerificacao t) {
        return t == TipoVerificacao.DOCUMENTACAO || t == TipoVerificacao.VALIDADE
                || t == TipoVerificacao.DADOS_OBRIGATORIOS;
    }

    private static boolean vigente(RestricaoRegulatoria x, LocalDate hoje) {
        if (x == null || hoje == null) {
            return false;
        }
        boolean iniciou = x.vigenteDesde() == null || !x.vigenteDesde().isAfter(hoje);
        boolean naoEncerrou = x.vigenteAte() == null || !x.vigenteAte().isBefore(hoje);
        return iniciou && naoEncerrou;
    }

    private static boolean preenchido(String s) {
        return s != null && !s.isBlank();
    }

    private static String normalizar(String s) {
        String n = java.text.Normalizer.normalize(s.trim(), java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "");
        return n.toLowerCase(Locale.ROOT).replace('_', ' ');
    }
}
