package com.eip.modules.logistics.api;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Public port of the logistics module: read-only shipment indicators of the current tenant for
 * a period. Backed by the shipment list query and by {@link MotorIndicadoresService}, so every
 * consumer sees the numbers of the logistics screens.
 */
public interface LogisticaIndicadoresPort {

    /**
     * Summarises the tenant's shipments whose ETD falls in the period. The tenant is resolved
     * from the request-scoped context and enforced by Row-Level Security.
     *
     * @param inicio first ETD day (inclusive), {@code null} for no lower bound
     * @param fim    last ETD day (inclusive), {@code null} for no upper bound
     */
    ResumoLogistico resumo(LocalDate inicio, LocalDate fim);

    /**
     * @param totalEmbarques    shipments in the period (any status)
     * @param embarquesAtivos   shipments neither ENTREGUE nor CANCELADO
     * @param atrasoMedioDias   mean delay in days (from {@code MotorIndicadoresService.calcularDiasAtraso})
     *                          over non-cancelled shipments with ETA; Sem_Dados when there is none
     * @param fretePorTonelada  {@code MotorIndicadoresService.calcularCustoPorTonelada} over delivered
     *                          shipments with BRL freight; Sem_Dados when there is none
     */
    record ResumoLogistico(
            long totalEmbarques,
            long embarquesAtivos,
            Indicador<BigDecimal> atrasoMedioDias,
            Indicador<BigDecimal> fretePorTonelada) {
    }
}
