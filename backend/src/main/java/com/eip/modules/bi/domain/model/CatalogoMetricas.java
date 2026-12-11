package com.eip.modules.bi.domain.model;

import static com.eip.modules.bi.domain.model.FonteMetrica.DASHBOARD_ANALYTICS;
import static com.eip.modules.bi.domain.model.FonteMetrica.FINANCE_INDICADORES;
import static com.eip.modules.bi.domain.model.FonteMetrica.MOTOR_INDICADORES;
import static com.eip.modules.bi.domain.model.FonteMetrica.PTAX;
import static com.eip.modules.bi.domain.model.FonteMetrica.RENTABILIDADE;
import static com.eip.modules.bi.domain.model.GrupoMetrica.EXPORTACOES;
import static com.eip.modules.bi.domain.model.GrupoMetrica.FINANCEIRO;
import static com.eip.modules.bi.domain.model.GrupoMetrica.LOGISTICA;
import static com.eip.modules.bi.domain.model.ParametroMetrica.CLIENTE_ID;
import static com.eip.modules.bi.domain.model.ParametroMetrica.PAIS;
import static com.eip.modules.bi.domain.model.ParametroMetrica.PERIODO_FIM;
import static com.eip.modules.bi.domain.model.ParametroMetrica.PERIODO_INICIO;
import static com.eip.modules.bi.domain.model.ParametroMetrica.PRODUTO_ID;
import static com.eip.modules.bi.domain.model.TipoWidgetBi.GRAFICO_BARRA;
import static com.eip.modules.bi.domain.model.TipoWidgetBi.GRAFICO_LINHA;
import static com.eip.modules.bi.domain.model.TipoWidgetBi.GRAFICO_PIZZA;
import static com.eip.modules.bi.domain.model.TipoWidgetBi.KPI;
import static com.eip.modules.bi.domain.model.TipoWidgetBi.MAPA;
import static com.eip.modules.bi.domain.model.TipoWidgetBi.TABELA;

import java.util.List;
import java.util.Optional;

/**
 * Catalogo_Metricas: lista fechada e imutavel das metricas que um Widget pode exibir. Cada
 * metrica aponta para a Funcao_Canonica de origem; nenhuma consulta aceita SQL, expressao ou
 * nome de coluna do cliente (o codigo da metrica e a unica entrada que varia). Dominio puro.
 *
 * <p>Todas as metricas listadas tem fonte real confirmada no codigo:
 * Contas a Receber e Pagamentos Pendentes ({@code FinanceIndicadoresPort}), Cambio USD/BRL
 * ({@code PtaxLookupApi}) e Frete ({@code MotorIndicadoresService.calcularCustoPorTonelada}).
 */
public final class CatalogoMetricas {

    private static final List<ParametroMetrica> FILTROS_EXPORTACAO =
            List.of(PERIODO_INICIO, PERIODO_FIM, PAIS, PRODUTO_ID, CLIENTE_ID);
    private static final List<ParametroMetrica> SO_PERIODO = List.of(PERIODO_INICIO, PERIODO_FIM);
    private static final List<ParametroMetrica> SEM_PARAMETROS = List.of();

    private static final List<TipoWidgetBi> SO_KPI = List.of(KPI);
    private static final List<TipoWidgetBi> SERIE_MENSAL = List.of(KPI, GRAFICO_LINHA, GRAFICO_BARRA, TABELA);
    private static final List<TipoWidgetBi> SERIE_CATEGORIA = List.of(KPI, GRAFICO_BARRA, GRAFICO_PIZZA, TABELA);
    private static final List<TipoWidgetBi> SERIE_PAIS = List.of(GRAFICO_BARRA, GRAFICO_PIZZA, TABELA, MAPA);

    /** Metricas em ordem estavel de exibicao. */
    public static final List<Metrica> METRICAS = List.of(
            // Exportacoes (DashboardAnalyticsService)
            new Metrica("EXPORTACOES_VOLUME", EXPORTACOES, "Volume embarcado", "MOEDA",
                    SO_KPI, FILTROS_EXPORTACAO, DASHBOARD_ANALYTICS, false),
            new Metrica("EXPORTACOES_VALOR", EXPORTACOES, "Valor exportado", "MOEDA",
                    SERIE_MENSAL, FILTROS_EXPORTACAO, DASHBOARD_ANALYTICS, false),
            new Metrica("EXPORTACOES_DESTINO", EXPORTACOES, "Exportacoes por destino", "MOEDA",
                    SERIE_PAIS, FILTROS_EXPORTACAO, DASHBOARD_ANALYTICS, false),
            // Financeiro (DashboardAnalyticsService)
            new Metrica("FINANCEIRO_RECEITA", FINANCEIRO, "Receita", "MOEDA",
                    SERIE_MENSAL, FILTROS_EXPORTACAO, DASHBOARD_ANALYTICS, false),
            new Metrica("FINANCEIRO_CUSTO", FINANCEIRO, "Custo", "MOEDA",
                    SO_KPI, FILTROS_EXPORTACAO, DASHBOARD_ANALYTICS, false),
            new Metrica("FINANCEIRO_LUCRO", FINANCEIRO, "Lucro", "MOEDA",
                    SO_KPI, FILTROS_EXPORTACAO, DASHBOARD_ANALYTICS, false),
            // Financeiro (finance.api e integration.api)
            new Metrica("FINANCEIRO_CONTAS_RECEBER", FINANCEIRO, "Contas a Receber", "MOEDA",
                    SO_KPI, SEM_PARAMETROS, FINANCE_INDICADORES, false),
            new Metrica("FINANCEIRO_PAGAMENTOS_PENDENTES", FINANCEIRO, "Pagamentos Pendentes", "MOEDA",
                    SO_KPI, SEM_PARAMETROS, FINANCE_INDICADORES, false),
            new Metrica("FINANCEIRO_CAMBIO_USD_BRL", FINANCEIRO, "Cambio USD/BRL", "TAXA_CAMBIO",
                    SO_KPI, SEM_PARAMETROS, PTAX, false),
            // Logistica (Motor_Indicadores)
            new Metrica("LOGISTICA_EMBARQUES", LOGISTICA, "Embarques", "QTD",
                    SO_KPI, SO_PERIODO, MOTOR_INDICADORES, false),
            new Metrica("LOGISTICA_PRAZO", LOGISTICA, "Prazo (dias de atraso)", "DIAS",
                    SO_KPI, SO_PERIODO, MOTOR_INDICADORES, false),
            new Metrica("LOGISTICA_FRETE", LOGISTICA, "Frete por tonelada", "MOEDA_POR_TONELADA",
                    SO_KPI, SO_PERIODO, MOTOR_INDICADORES, false),
            // Rentabilidade (RentabilidadeService)
            new Metrica("RENTABILIDADE_SCORE", GrupoMetrica.RENTABILIDADE, "Score de rentabilidade", "PONTOS",
                    SO_KPI, SO_PERIODO, RENTABILIDADE, false),
            new Metrica("RENTABILIDADE_MARGEM", GrupoMetrica.RENTABILIDADE, "Margem", "PERCENTUAL",
                    SO_KPI, SO_PERIODO, RENTABILIDADE, false),
            new Metrica("RENTABILIDADE_RISCO", GrupoMetrica.RENTABILIDADE, "Risco", "PONTOS",
                    SO_KPI, SO_PERIODO, RENTABILIDADE, false),
            // Compliance (compliance.api)
            new Metrica("COMPLIANCE_REGULAMENTACOES_ATIVAS", GrupoMetrica.COMPLIANCE, "Regulamentacoes ativas", "QTD",
                    SO_KPI, SEM_PARAMETROS, FonteMetrica.COMPLIANCE_INDICADORES, false),
            new Metrica("COMPLIANCE_NAO_CONFORMIDADES", GrupoMetrica.COMPLIANCE, "Nao conformidades", "QTD",
                    SO_KPI, SEM_PARAMETROS, FonteMetrica.COMPLIANCE_INDICADORES, false),
            new Metrica("COMPLIANCE_LICENCAS_VENCENDO", GrupoMetrica.COMPLIANCE, "Licencas vencendo em 30 dias", "QTD",
                    SO_KPI, SEM_PARAMETROS, FonteMetrica.COMPLIANCE_INDICADORES, false),
            new Metrica("COMPLIANCE_EXPORTACOES_BLOQUEADAS", GrupoMetrica.COMPLIANCE, "Exportacoes bloqueadas", "QTD",
                    SO_KPI, SEM_PARAMETROS, FonteMetrica.COMPLIANCE_INDICADORES, false),
            new Metrica("COMPLIANCE_MATCHES_SANCOES", GrupoMetrica.COMPLIANCE, "Matches em listas de sancoes", "QTD",
                    SO_KPI, SEM_PARAMETROS, FonteMetrica.COMPLIANCE_INDICADORES, false));

    private CatalogoMetricas() {
    }

    /** Busca exata (sensivel a caixa) pelo codigo; vazio quando fora do catalogo. */
    public static Optional<Metrica> porCodigo(String codigo) {
        if (codigo == null) {
            return Optional.empty();
        }
        return METRICAS.stream().filter(m -> m.codigo().equals(codigo)).findFirst();
    }
}
