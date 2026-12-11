package com.eip.modules.compliance.domain.regulamentacao;

import com.eip.modules.compliance.domain.model.Criticidade;
import com.eip.modules.compliance.domain.model.RegulamentacaoStatus;
import com.eip.modules.compliance.domain.motor.MotorCompliance;
import java.time.LocalDate;
import java.util.Collection;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Motor_Regulatorio: pure, deterministic regulation functions (Formulas R1 and R2). No I/O, no clock, no AI:
 * the query date {@code hoje} (Data_Consulta) is always a parameter and every input is an immutable value loaded
 * by the application layer. Not a Spring bean on purpose, following {@link MotorCompliance}.
 */
public final class MotorRegulatorio {

    /** Days ahead (and back) of the query date used by the "expiring" and "recent changes" KPIs. */
    public static final int JANELA_VENCIMENTO_DIAS = MotorCompliance.JANELA_VENCIMENTO_DIAS;

    /** Days before the query date in which a history event still counts as a recent change. */
    public static final int JANELA_ALTERACOES_DIAS = 30;

    // ---------------------------------------------------------------- Inputs

    /**
     * Regulation data needed by the KPIs. {@code datasEventosHistorico} holds the dates of the entries of
     * {@code regulamentacao_historico} for the regulation.
     */
    public record EntradaRegulamentacao(
            String id, String paisCodigo, RegulamentacaoStatus status, Criticidade criticidade,
            LocalDate vigenciaInicio, LocalDate vigenciaFim, List<LocalDate> datasEventosHistorico) {

        public EntradaRegulamentacao {
            datasEventosHistorico = datasEventosHistorico == null ? List.of() : List.copyOf(datasEventosHistorico);
        }
    }

    /** Pair (open export, mandatory requirement without valid certificate or license) of a product. */
    public record NaoConformidade(String exportacaoId, String exigenciaId, String produtoId) {
    }

    /**
     * Counts supplied by other engines and ports (Motor_Impacto, Motor_Compliance, CertificadosVigentesPort), so
     * the rule is not duplicated here.
     *
     * @param operacoesImpactadas       open exports plus active shipments affected (Motor_Impacto, Requirement 4)
     * @param licencasAVencer           licenses with effective status A_VENCER (Motor_Compliance)
     * @param certificadosVencendo      valid certificates with expiry inside the window
     */
    public record EntradaKpis(
            List<EntradaRegulamentacao> regulamentacoes, long operacoesImpactadas,
            List<NaoConformidade> naoConformidades, long licencasAVencer, long certificadosVencendo) {

        public EntradaKpis {
            regulamentacoes = regulamentacoes == null ? List.of() : List.copyOf(regulamentacoes);
            naoConformidades = naoConformidades == null ? List.of() : List.copyOf(naoConformidades);
        }
    }

    // ---------------------------------------------------------------- Outputs

    /** The eight KPIs of the Tela_Regulamentacoes. */
    public record Kpis(
            long regulamentacoesAtivas, long alteracoesRecentes, long operacoesImpactadas, long naoConformidades,
            long riscosCriticos, long obrigacoesProxVencimento, long paisesMonitorados,
            long produtosComPendencias) {
    }

    // ------------------------------------------------- Motor_Impacto inputs

    /** Message returned when the regulation has neither affected products nor NCM (Requirement 4.4). */
    public static final String MENSAGEM_SEM_PRODUTO_NCM = "Informe produtos ou NCM afetados para calcular o impacto";

    /** Reason of the cost and adaptation-deadline Sem_Dados (Requirement 4.6). */
    public static final String MOTIVO_SEM_CUSTO_PRAZO = "Sem fonte de custo ou prazo";

    /**
     * Requirement of a regulation with the coverage flags already resolved by the application layer
     * ({@code CertificadosVigentesPort} for certificates, Motor_Compliance for licenses).
     */
    public record ExigenciaRegulamentacao(
            String id, String descricao, boolean exigeCertificado, boolean certificadoVigente,
            boolean exigeLicenca, boolean licencaVigente) {

        /** Covered when every kind it demands has a valid cover; a requirement demanding nothing is covered. */
        public boolean coberta() {
            return (!exigeCertificado || certificadoVigente) && (!exigeLicenca || licencaVigente);
        }
    }

    /** Regulation data needed by the Motor_Impacto. A null validity start counts as already started. */
    public record EntradaImpacto(
            String id, String paisCodigo, LocalDate vigenciaInicio, LocalDate vigenciaFim,
            Collection<String> produtosAfetados, Collection<String> ncmAfetados,
            List<ExigenciaRegulamentacao> exigencias) {

        public EntradaImpacto {
            produtosAfetados = produtosAfetados == null ? Set.of() : Set.copyOf(produtosAfetados);
            ncmAfetados = ncmAfetados == null ? List.of() : List.copyOf(ncmAfetados);
            exigencias = exigencias == null ? List.of() : List.copyOf(exigencias);
        }
    }

    /**
     * Export, shipment, license or certificate already loaded for the Tenant. {@code rotulo} is the display
     * reference (export reference, shipment number, official license number or certificate type).
     */
    public record RegistroOperacional(
            String id, String rotulo, String paisDestino, String ncm, String produtoId) {
    }

    /** Operational records of the Tenant evaluated by the Motor_Impacto. */
    public record DadosOperacionais(
            List<RegistroOperacional> exportacoes, List<RegistroOperacional> embarques,
            List<RegistroOperacional> licencas, List<RegistroOperacional> certificados) {

        public DadosOperacionais {
            exportacoes = exportacoes == null ? List.of() : List.copyOf(exportacoes);
            embarques = embarques == null ? List.of() : List.copyOf(embarques);
            licencas = licencas == null ? List.of() : List.copyOf(licencas);
            certificados = certificados == null ? List.of() : List.copyOf(certificados);
        }
    }

    // ------------------------------------------------ Motor_Impacto outputs

    public record RegistroAfetado(String id, String rotulo) {
    }

    /** Coverage classification of one requirement of an applicable regulation. */
    public record CoberturaExigencia(String regulamentacaoId, String exigenciaId, boolean coberta) {
    }

    /**
     * Motor_Impacto result (Formula R3). Cost and deadline are always Sem_Dados (Requirement 4.6);
     * {@code mensagem} is non-null only for the zero-impact case of Requirement 4.4.
     */
    public record ResultadoImpacto(
            List<RegistroAfetado> exportacoesAfetadas, List<RegistroAfetado> embarquesAfetados,
            List<RegistroAfetado> licencasAfetadas, List<RegistroAfetado> certificadosAfetados,
            List<CoberturaExigencia> exigencias, MotorCompliance.Indicador<java.math.BigDecimal> custoEstimado,
            MotorCompliance.Indicador<String> prazoAdaptacao, String mensagem) {

        public ResultadoImpacto {
            exportacoesAfetadas = List.copyOf(exportacoesAfetadas);
            embarquesAfetados = List.copyOf(embarquesAfetados);
            licencasAfetadas = List.copyOf(licencasAfetadas);
            certificadosAfetados = List.copyOf(certificadosAfetados);
            exigencias = List.copyOf(exigencias);
        }

        /** Open exports plus active shipments affected (feeds {@link EntradaKpis#operacoesImpactadas()}). */
        public long operacoesImpactadas() {
            return exportacoesAfetadas.size() + embarquesAfetados.size();
        }
    }

    private MotorRegulatorio() {
    }

    // ------------------------------------------------------------ Formula R1

    /**
     * Effective status (R1): {@code EXPIRADA} when the stored status is {@code ATIVA} and the validity end is
     * before {@code hoje}; otherwise the stored status.
     */
    public static RegulamentacaoStatus calcularStatusEfetivo(
            RegulamentacaoStatus status, LocalDate vigenciaFim, LocalDate hoje) {
        if (status == RegulamentacaoStatus.ATIVA && vigenciaFim != null && vigenciaFim.isBefore(hoje)) {
            return RegulamentacaoStatus.EXPIRADA;
        }
        return status;
    }

    /** Effective status of an input regulation (R1). */
    public static RegulamentacaoStatus calcularStatusEfetivo(EntradaRegulamentacao r, LocalDate hoje) {
        return calcularStatusEfetivo(r.status(), r.vigenciaFim(), hoje);
    }

    /** Count of regulations per effective status; the sum of the values is the total of regulations. */
    public static Map<RegulamentacaoStatus, Long> contarPorStatusEfetivo(
            Collection<EntradaRegulamentacao> regulamentacoes, LocalDate hoje) {
        Map<RegulamentacaoStatus, Long> contagem = new EnumMap<>(RegulamentacaoStatus.class);
        for (RegulamentacaoStatus s : RegulamentacaoStatus.values()) {
            contagem.put(s, 0L);
        }
        for (EntradaRegulamentacao r : regulamentacoes) {
            contagem.merge(calcularStatusEfetivo(r, hoje), 1L, Long::sum);
        }
        return contagem;
    }

    // ------------------------------------------------------------ Formula R2

    /**
     * Active regulation (R2): effective status {@code ATIVA} and {@code hoje} inside
     * {@code [vigenciaInicio, vigenciaFim ?? +infinity)}. A null start counts as already started.
     */
    public static boolean estaAtiva(EntradaRegulamentacao r, LocalDate hoje) {
        if (calcularStatusEfetivo(r, hoje) != RegulamentacaoStatus.ATIVA) {
            return false;
        }
        boolean iniciada = r.vigenciaInicio() == null || !r.vigenciaInicio().isAfter(hoje);
        boolean naoEncerrada = r.vigenciaFim() == null || !r.vigenciaFim().isBefore(hoje);
        return iniciada && naoEncerrada;
    }

    /** KPIs of the Tela_Regulamentacoes (R2). */
    public static Kpis calcularKpis(EntradaKpis entrada, LocalDate hoje) {
        long ativas = 0;
        long alteracoesRecentes = 0;
        long riscosCriticos = 0;
        long regulamentacoesVencendo = 0;
        Set<String> paises = new HashSet<>();
        LocalDate inicioJanelaAlteracoes = hoje.minusDays(JANELA_ALTERACOES_DIAS);
        LocalDate fimJanelaVencimento = hoje.plusDays(JANELA_VENCIMENTO_DIAS);

        for (EntradaRegulamentacao r : entrada.regulamentacoes()) {
            boolean recente = r.datasEventosHistorico().stream()
                    .anyMatch(d -> d != null && !d.isBefore(inicioJanelaAlteracoes) && !d.isAfter(hoje));
            if (recente) {
                alteracoesRecentes++;
            }
            if (!estaAtiva(r, hoje)) {
                continue;
            }
            ativas++;
            if (r.criticidade() == Criticidade.CRITICA) {
                riscosCriticos++;
            }
            if (r.paisCodigo() != null) {
                paises.add(r.paisCodigo());
            }
            if (r.vigenciaFim() != null && !r.vigenciaFim().isAfter(fimJanelaVencimento)) {
                regulamentacoesVencendo++;
            }
        }

        Set<String> produtosComPendencias = new HashSet<>();
        for (NaoConformidade n : entrada.naoConformidades()) {
            if (n.produtoId() != null) {
                produtosComPendencias.add(n.produtoId());
            }
        }

        long obrigacoes = entrada.licencasAVencer() + entrada.certificadosVencendo() + regulamentacoesVencendo;
        return new Kpis(
                ativas, alteracoesRecentes, entrada.operacoesImpactadas(), entrada.naoConformidades().size(),
                riscosCriticos, obrigacoes, paises.size(), produtosComPendencias.size());
    }

    // ------------------------------------------------------------ Formula R3

    /**
     * Motor_Impacto (R3) for a single regulation. A record is affected when its destination country equals the
     * regulation country, {@code hoje} is inside the regulation validity, and its NCM starts with an affected NCM
     * or its product is an affected product. Deterministic: same inputs give the same result, in input order.
     */
    public static ResultadoImpacto calcularMotorImpacto(
            EntradaImpacto regulamentacao, DadosOperacionais dados, LocalDate hoje) {
        return calcularMotorImpacto(List.of(regulamentacao), dados, hoje);
    }

    /**
     * Consolidated Motor_Impacto over several regulations (Requirement 4.5): a record affected by more than one
     * regulation appears once; requirements are listed per regulation that applies to at least one affected
     * record scope (country and validity, with products or NCM informed).
     */
    public static ResultadoImpacto calcularMotorImpacto(
            Collection<EntradaImpacto> regulamentacoes, DadosOperacionais dados, LocalDate hoje) {
        Map<String, RegistroAfetado> exportacoes = new java.util.LinkedHashMap<>();
        Map<String, RegistroAfetado> embarques = new java.util.LinkedHashMap<>();
        Map<String, RegistroAfetado> licencas = new java.util.LinkedHashMap<>();
        Map<String, RegistroAfetado> certificados = new java.util.LinkedHashMap<>();
        List<CoberturaExigencia> exigencias = new java.util.ArrayList<>();
        boolean algumaSemEscopo = false;
        boolean algumaComEscopo = false;

        for (EntradaImpacto r : regulamentacoes) {
            if (r.produtosAfetados().isEmpty() && r.ncmAfetados().isEmpty()) {
                algumaSemEscopo = true;
                continue;
            }
            algumaComEscopo = true;
            if (!dentroDaVigencia(r, hoje)) {
                continue;
            }
            acumularAfetados(r, dados.exportacoes(), exportacoes);
            acumularAfetados(r, dados.embarques(), embarques);
            acumularAfetados(r, dados.licencas(), licencas);
            acumularAfetados(r, dados.certificados(), certificados);
            for (ExigenciaRegulamentacao e : r.exigencias()) {
                exigencias.add(new CoberturaExigencia(r.id(), e.id(), e.coberta()));
            }
        }

        String mensagem = algumaSemEscopo && !algumaComEscopo ? MENSAGEM_SEM_PRODUTO_NCM : null;
        return new ResultadoImpacto(
                List.copyOf(exportacoes.values()), List.copyOf(embarques.values()),
                List.copyOf(licencas.values()), List.copyOf(certificados.values()), exigencias,
                MotorCompliance.Indicador.semDados(MOTIVO_SEM_CUSTO_PRAZO),
                MotorCompliance.Indicador.semDados(MOTIVO_SEM_CUSTO_PRAZO), mensagem);
    }

    // ------------------------------------------------------------ Formula R4 (Matriz_Pais_Produto)

    /** Motivo de Sem_Dados de um par sem regulamentacao, exigencia nem restricao (Requisito 5.6). */
    public static final String MOTIVO_SEM_REGRA = "Sem regra cadastrada";

    /**
     * Insumos de um par (pais, produto), ja resolvidos pela aplicacao a partir de CertificadosVigentesPort,
     * Motor_Compliance e restricoes vigentes na Data_Consulta.
     */
    public record EntradaMatriz(boolean embargoOuProibicao, int outrasRestricoes, int regulamentacoesAtivas,
            int exigenciasObrigatorias, int exigenciasSemCobertura, int coberturasVencidas, boolean licencaExigida,
            long certificadosVigentes, long licencasVigentes) {
    }

    /** Linha calculada; {@code permitido}, {@code risco} e {@code compliance} nulos indicam Sem_Dados. */
    public record LinhaMatriz(String permitido, long certificados, long licencas, Criticidade risco,
            String compliance, String semDados) {
    }

    /**
     * Formula R4. Permitido: NAO com embargo/proibicao; CONDICIONAL com exigencia obrigatoria ou licenca exigida;
     * SIM nos demais casos. Compliance: NAO_CONFORME com cobertura vencida ou embargo/proibicao; PENDENTE com
     * exigencia obrigatoria sem cobertura; CONFORME nos demais. Risco: CRITICA com embargo/proibicao, ALTA com
     * exigencia sem cobertura ou cobertura vencida, MEDIA com restricao de outro tipo ou par condicional, BAIXA nos
     * demais. Sem nenhuma regra, Sem_Dados.
     */
    public static LinhaMatriz calcularLinhaMatriz(EntradaMatriz e) {
        boolean temRegra = e.embargoOuProibicao() || e.outrasRestricoes() > 0 || e.regulamentacoesAtivas() > 0
                || e.exigenciasObrigatorias() > 0 || e.licencaExigida();
        if (!temRegra) {
            return new LinhaMatriz(null, e.certificadosVigentes(), e.licencasVigentes(), null, null,
                    MOTIVO_SEM_REGRA);
        }
        String permitido = e.embargoOuProibicao() ? "NAO"
                : (e.exigenciasObrigatorias() > 0 || e.licencaExigida()) ? "CONDICIONAL" : "SIM";
        String compliance = (e.embargoOuProibicao() || e.coberturasVencidas() > 0) ? "NAO_CONFORME"
                : e.exigenciasSemCobertura() > 0 ? "PENDENTE" : "CONFORME";
        Criticidade risco;
        if (e.embargoOuProibicao()) {
            risco = Criticidade.CRITICA;
        } else if (e.exigenciasSemCobertura() > 0 || e.coberturasVencidas() > 0) {
            risco = Criticidade.ALTA;
        } else if (e.outrasRestricoes() > 0 || "CONDICIONAL".equals(permitido)) {
            risco = Criticidade.MEDIA;
        } else {
            risco = Criticidade.BAIXA;
        }
        return new LinhaMatriz(permitido, e.certificadosVigentes(), e.licencasVigentes(), risco, compliance, null);
    }

    // ------------------------------------------------------------ Formula R5 (score de risco)

    /**
     * Score de risco 0..100 de uma regulamentacao (Requisito 3.6): base pela criticidade (BAIXA 10, MEDIA 30,
     * ALTA 55, CRITICA 75), mais 3 pontos por operacao afetada (maximo 15), mais 5 por exigencia obrigatoria sem
     * cobertura (maximo 10), limitado a 100. Fora do status efetivo ATIVA o score e dividido por 2 (arredondado
     * para cima).
     */
    public static int calcularScoreRisco(Criticidade criticidade, RegulamentacaoStatus statusEfetivo,
            long operacoesAfetadas, long exigenciasSemCobertura) {
        int base = switch (criticidade == null ? Criticidade.BAIXA : criticidade) {
            case BAIXA -> 10;
            case MEDIA -> 30;
            case ALTA -> 55;
            case CRITICA -> 75;
        };
        long score = base + Math.min(15, 3 * Math.max(0, operacoesAfetadas))
                + Math.min(10, 5 * Math.max(0, exigenciasSemCobertura));
        score = Math.min(100, score);
        if (statusEfetivo != RegulamentacaoStatus.ATIVA) {
            score = (score + 1) / 2;
        }
        return (int) score;
    }

    private static boolean dentroDaVigencia(EntradaImpacto r, LocalDate hoje) {
        boolean iniciada = r.vigenciaInicio() == null || !r.vigenciaInicio().isAfter(hoje);
        boolean naoEncerrada = r.vigenciaFim() == null || !r.vigenciaFim().isBefore(hoje);
        return iniciada && naoEncerrada;
    }

    private static void acumularAfetados(
            EntradaImpacto r, List<RegistroOperacional> registros, Map<String, RegistroAfetado> destino) {
        for (RegistroOperacional reg : registros) {
            if (afeta(r, reg)) {
                destino.putIfAbsent(reg.id(), new RegistroAfetado(reg.id(), reg.rotulo()));
            }
        }
    }

    /** Country and (NCM prefix or product) criterion of R3; the validity is checked by the caller. */
    private static boolean afeta(EntradaImpacto r, RegistroOperacional reg) {
        if (r.paisCodigo() == null || reg.paisDestino() == null
                || !r.paisCodigo().trim().equalsIgnoreCase(reg.paisDestino().trim())) {
            return false;
        }
        if (reg.produtoId() != null && r.produtosAfetados().contains(reg.produtoId())) {
            return true;
        }
        String ncm = apenasDigitos(reg.ncm());
        if (ncm.isEmpty()) {
            return false;
        }
        for (String prefixo : r.ncmAfetados()) {
            String p = apenasDigitos(prefixo);
            if (!p.isEmpty() && ncm.startsWith(p)) {
                return true;
            }
        }
        return false;
    }

    private static String apenasDigitos(String valor) {
        return valor == null ? "" : valor.replaceAll("\\D", "");
    }
}
