package com.eip.modules.bi.application;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;

import com.eip.modules.bi.domain.model.Metrica;
import com.eip.modules.bi.domain.model.ParametroMetrica;
import com.eip.modules.bi.domain.model.WidgetDado;
import com.eip.modules.bi.domain.model.WidgetDado.PontoSerie;
import com.eip.modules.bi.domain.port.in.ConsultarDadosWidgetUseCase;
import com.eip.modules.bi.domain.port.in.ConsultarMetricasUseCase;
import com.eip.modules.export.api.ExportacaoIndicadoresPort;
import com.eip.modules.export.api.ExportacaoIndicadoresPort.ResumoExportacoes;
import com.eip.modules.finance.api.FinanceIndicadoresPort;
import com.eip.modules.finance.api.FinanceIndicadoresPort.ResumoFinanceiroIndicador;
import com.eip.modules.finance.api.RentabilidadeIndicadoresPort;
import com.eip.modules.finance.api.RentabilidadeIndicadoresPort.ResumoRentabilidade;
import com.eip.modules.integration.api.PtaxLookupApi;
import com.eip.modules.logistics.api.Indicador;
import com.eip.modules.logistics.api.LogisticaIndicadoresPort;
import com.eip.modules.logistics.api.LogisticaIndicadoresPort.ResumoLogistico;

import lombok.RequiredArgsConstructor;

/**
 * Resolves a {@code metricCode} and its parameters to the value returned by the metric's
 * Funcao_Canonica, through the {@code api} ports of the other modules only. The value is never
 * recomputed here (the only arithmetic is the period-over-period variation and, for Custo,
 * {@code receita - lucro} over the same analytics result). No dynamic SQL: the metric code
 * selects one of the fixed calls below, and parameters are validated by the catalogue first.
 */
@Service
@RequiredArgsConstructor
public class WidgetDataService implements ConsultarDadosWidgetUseCase {

    static final String SEM_EXPORTACOES = "Sem exportacoes no periodo";
    static final String SEM_LUCRO = "Sem lucro estimado no periodo";
    static final String SEM_EMBARQUES = "Sem embarques no periodo";
    static final String SEM_LANCAMENTOS = "Sem lancamentos financeiros em aberto";
    static final String SEM_PTAX = "Sem cotacao PTAX publicada para a data";
    static final String SEM_ANALISES = "Sem analises de rentabilidade no periodo";
    static final String SEM_RISCO = "Risco nao e registrado nas analises de rentabilidade";

    private static final int SCALE = 2;

    private final ConsultarMetricasUseCase catalogo;
    private final ExportacaoIndicadoresPort exportacoes;
    private final LogisticaIndicadoresPort logistica;
    private final FinanceIndicadoresPort financeiro;
    private final RentabilidadeIndicadoresPort rentabilidade;
    private final PtaxLookupApi ptax;
    private final com.eip.modules.compliance.api.RegulamentacaoIndicadoresPort regulamentacoes;
    private final com.eip.modules.compliance.api.LicencaIndicadoresPort licencas;
    private final com.eip.modules.compliance.api.ExportacaoBloqueadaPort bloqueadas;
    private final com.eip.modules.compliance.api.SancoesIndicadoresPort sancoes;

    @Override
    public WidgetDado dados(String metricCode, Map<String, String> parametros) {
        return dados(metricCode, parametros, LocalDate.now());
    }

    /** Same as {@link #dados(String, Map)} with the reference date (PTAX quote) injected. */
    public WidgetDado dados(String metricCode, Map<String, String> parametros, LocalDate hoje) {
        Metrica metrica = catalogo.validar(metricCode, parametros);
        Filtro filtro = Filtro.de(parametros);
        Leitura atual = ler(metrica, filtro, hoje);
        if (atual.valor() == null) {
            return WidgetDado.semDados(atual.semDados());
        }
        return WidgetDado.de(atual.valor(), variacao(metrica, filtro, atual.valor(), hoje), atual.serie());
    }

    /**
     * (atual - anterior) / anterior x 100 against the equivalent previous period (same length,
     * ending the day before the period starts). Only for period-aware metrics with a closed
     * period; {@code null} (Sem_Dados) when the previous value is absent or zero.
     */
    private BigDecimal variacao(Metrica metrica, Filtro filtro, BigDecimal atual, LocalDate hoje) {
        if (!aceitaPeriodo(metrica) || filtro.inicio() == null || filtro.fim() == null) {
            return null;
        }
        long dias = ChronoUnit.DAYS.between(filtro.inicio(), filtro.fim()) + 1;
        LocalDate fimAnterior = filtro.inicio().minusDays(1);
        Filtro anteriorFiltro = filtro.comPeriodo(fimAnterior.minusDays(dias - 1), fimAnterior);
        BigDecimal anterior = ler(metrica, anteriorFiltro, hoje).valor();
        if (anterior == null || anterior.signum() == 0) {
            return null;
        }
        return atual.subtract(anterior)
                .multiply(BigDecimal.valueOf(100))
                .divide(anterior.abs(), SCALE, RoundingMode.HALF_UP);
    }

    private static boolean aceitaPeriodo(Metrica metrica) {
        return metrica.aceita(ParametroMetrica.PERIODO_INICIO) && metrica.aceita(ParametroMetrica.PERIODO_FIM);
    }

    private Leitura ler(Metrica metrica, Filtro f, LocalDate hoje) {
        return switch (metrica.codigo()) {
            case "EXPORTACOES_VOLUME" -> {
                ResumoExportacoes r = resumoExportacoes(f);
                yield r.totalEmbarcado() == null ? Leitura.sem(SEM_EXPORTACOES) : Leitura.de(r.totalEmbarcado());
            }
            case "EXPORTACOES_VALOR", "FINANCEIRO_RECEITA" -> {
                ResumoExportacoes r = resumoExportacoes(f);
                yield semExportacoes(r)
                        ? Leitura.sem(SEM_EXPORTACOES)
                        : Leitura.de(r.totalExportacoes(),
                                r.porMes().stream().map(p -> new PontoSerie(p.mes(), p.valor())).toList());
            }
            case "EXPORTACOES_DESTINO" -> {
                ResumoExportacoes r = resumoExportacoes(f);
                yield semExportacoes(r)
                        ? Leitura.sem(SEM_EXPORTACOES)
                        : Leitura.de(r.totalExportacoes(),
                                r.porPais().stream().map(p -> new PontoSerie(p.pais(), p.valor())).toList());
            }
            case "FINANCEIRO_CUSTO" -> {
                ResumoExportacoes r = resumoExportacoes(f);
                yield semExportacoes(r) ? Leitura.sem(SEM_EXPORTACOES)
                        : r.lucroEstimado() == null ? Leitura.sem(SEM_LUCRO)
                        : Leitura.de(r.totalExportacoes().subtract(r.lucroEstimado()));
            }
            case "FINANCEIRO_LUCRO" -> {
                ResumoExportacoes r = resumoExportacoes(f);
                yield semExportacoes(r) ? Leitura.sem(SEM_EXPORTACOES)
                        : r.lucroEstimado() == null ? Leitura.sem(SEM_LUCRO)
                        : Leitura.de(r.lucroEstimado());
            }
            case "FINANCEIRO_CONTAS_RECEBER" -> {
                ResumoFinanceiroIndicador r = financeiro.resumo();
                yield semLancamentos(r) ? Leitura.sem(SEM_LANCAMENTOS) : Leitura.de(r.contasAReceber());
            }
            case "FINANCEIRO_PAGAMENTOS_PENDENTES" -> {
                ResumoFinanceiroIndicador r = financeiro.resumo();
                yield semLancamentos(r) ? Leitura.sem(SEM_LANCAMENTOS) : Leitura.de(r.pagamentosPendentes());
            }
            case "FINANCEIRO_CAMBIO_USD_BRL" -> ptax.cotacaoVenda("USD", hoje)
                    .map(c -> Leitura.de(c.taxaVenda()))
                    .orElseGet(() -> Leitura.sem(SEM_PTAX));
            case "LOGISTICA_EMBARQUES" -> {
                ResumoLogistico r = logistica.resumo(f.inicio(), f.fim());
                yield r.totalEmbarques() == 0
                        ? Leitura.sem(SEM_EMBARQUES)
                        : Leitura.de(BigDecimal.valueOf(r.totalEmbarques()));
            }
            case "LOGISTICA_PRAZO" -> leitura(logistica.resumo(f.inicio(), f.fim()).atrasoMedioDias());
            case "LOGISTICA_FRETE" -> leitura(logistica.resumo(f.inicio(), f.fim()).fretePorTonelada());
            case "RENTABILIDADE_SCORE" -> {
                ResumoRentabilidade r = rentabilidade.resumo(f.inicio(), f.fim());
                yield r.scoreMedio() == null ? Leitura.sem(SEM_ANALISES) : Leitura.de(r.scoreMedio());
            }
            case "RENTABILIDADE_MARGEM" -> {
                ResumoRentabilidade r = rentabilidade.resumo(f.inicio(), f.fim());
                yield r.margemMedia() == null ? Leitura.sem(SEM_ANALISES) : Leitura.de(r.margemMedia());
            }
            case "RENTABILIDADE_RISCO" -> Leitura.sem(SEM_RISCO);
            case "COMPLIANCE_REGULAMENTACOES_ATIVAS" ->
                    Leitura.de(BigDecimal.valueOf(regulamentacoes.indicadores().regulamentacoesAtivas()));
            case "COMPLIANCE_NAO_CONFORMIDADES" ->
                    Leitura.de(BigDecimal.valueOf(regulamentacoes.indicadores().naoConformidades()));
            case "COMPLIANCE_LICENCAS_VENCENDO" -> Leitura.de(BigDecimal.valueOf(licencas.indicadores().vencendo30Dias()));
            case "COMPLIANCE_EXPORTACOES_BLOQUEADAS" -> Leitura.de(BigDecimal.valueOf(bloqueadas.contarBloqueadas()));
            case "COMPLIANCE_MATCHES_SANCOES" -> {
                var s = sancoes.indicadores();
                yield s.listasAtivas() == 0 ? Leitura.sem("Nenhuma lista de sancoes configurada")
                        : Leitura.de(BigDecimal.valueOf(s.matchesEncontrados()));
            }
            default -> throw com.eip.modules.bi.domain.model.MetricaInvalidaException
                    .metricaDesconhecida(metrica.codigo());
        };
    }

    private ResumoExportacoes resumoExportacoes(Filtro f) {
        return exportacoes.resumo(f.inicio(), f.fim(), f.paises(), f.produtos(), f.clientes());
    }

    private static boolean semExportacoes(ResumoExportacoes r) {
        return r.totalExportacoes() == null || r.totalExportacoes().signum() == 0;
    }

    private static boolean semLancamentos(ResumoFinanceiroIndicador r) {
        return isZero(r.contasAReceber()) && isZero(r.pagamentosPendentes());
    }

    private static boolean isZero(BigDecimal v) {
        return v == null || v.signum() == 0;
    }

    private static Leitura leitura(Indicador<BigDecimal> i) {
        return i.semDados() || i.valor() == null ? Leitura.sem(i.motivo()) : Leitura.de(i.valor());
    }

    /** Validated parameters of a Widget. */
    private record Filtro(LocalDate inicio, LocalDate fim, List<String> paises,
            List<UUID> produtos, List<UUID> clientes) {

        static Filtro de(Map<String, String> p) {
            if (p == null) {
                return new Filtro(null, null, null, null, null);
            }
            String pais = valor(p, ParametroMetrica.PAIS);
            String produto = valor(p, ParametroMetrica.PRODUTO_ID);
            String cliente = valor(p, ParametroMetrica.CLIENTE_ID);
            return new Filtro(
                    data(valor(p, ParametroMetrica.PERIODO_INICIO)),
                    data(valor(p, ParametroMetrica.PERIODO_FIM)),
                    pais == null ? null : List.of(pais),
                    produto == null ? null : List.of(UUID.fromString(produto)),
                    cliente == null ? null : List.of(UUID.fromString(cliente)));
        }

        Filtro comPeriodo(LocalDate novoInicio, LocalDate novoFim) {
            return new Filtro(novoInicio, novoFim, paises, produtos, clientes);
        }

        private static String valor(Map<String, String> p, ParametroMetrica chave) {
            String v = p.get(chave.chave());
            return v == null || v.isBlank() ? null : v.strip();
        }

        private static LocalDate data(String v) {
            return v == null ? null : LocalDate.parse(v);
        }
    }

    /** Value read from the canonical function: a value (with optional series) or a Sem_Dados reason. */
    private record Leitura(BigDecimal valor, List<PontoSerie> serie, String semDados) {

        static Leitura de(BigDecimal valor) {
            return new Leitura(valor, List.of(), null);
        }

        static Leitura de(BigDecimal valor, List<PontoSerie> serie) {
            return new Leitura(valor, serie, null);
        }

        static Leitura sem(String motivo) {
            return new Leitura(null, List.of(), motivo);
        }
    }
}
