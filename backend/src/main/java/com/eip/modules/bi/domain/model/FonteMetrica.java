package com.eip.modules.bi.domain.model;

/**
 * Funcao_Canonica de origem de uma metrica. Cada metrica do catalogo resolve para exatamente uma
 * fonte; o valor devolvido ao Widget e sempre o da fonte, sem recalculo paralelo.
 */
public enum FonteMetrica {
    /** {@code DashboardAnalyticsUseCase.analytics} (modulo export): KPIs e series por mes/pais/produto. */
    DASHBOARD_ANALYTICS,
    /** {@code MotorIndicadoresService} (modulo logistics): embarques, prazo e frete por tonelada. */
    MOTOR_INDICADORES,
    /** Analises de rentabilidade do modulo finance (score, margem, risco). */
    RENTABILIDADE,
    /** {@code FinanceIndicadoresPort.resumo} (modulo finance): contas a receber e pagamentos pendentes. */
    FINANCE_INDICADORES,
    /** {@code PtaxLookupApi.cotacaoVenda} (modulo integration): cambio USD/BRL do BACEN. */
    PTAX,
    /** Portas compliance.api: Motor_Regulatorio, Motor_Compliance, Motor_Correspondencia. */
    COMPLIANCE_INDICADORES
}
