package com.eip.modules.finance.api;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Public port of the finance module exposing the headline figures of the tenant's saved
 * profitability analyses. Backed by the same query used by the profitability screen.
 */
public interface RentabilidadeIndicadoresPort {

    /**
     * Averages the analyses created in the period (limited to the latest analyses the profitability
     * screen lists). The tenant is resolved from the request-scoped context and enforced by RLS.
     *
     * @param inicio first creation day (inclusive), {@code null} for no lower bound
     * @param fim    last creation day (inclusive), {@code null} for no upper bound
     */
    ResumoRentabilidade resumo(LocalDate inicio, LocalDate fim);

    /**
     * @param totalAnalises analyses in the period
     * @param scoreMedio    mean score of the analyses with a score; {@code null} when there is none
     * @param margemMedia   mean margin in percent of the analyses with a margin; {@code null} when there is none
     */
    record ResumoRentabilidade(long totalAnalises, BigDecimal scoreMedio, BigDecimal margemMedia) {
    }
}
