package com.eip.modules.export.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Public port of the export module exposing the dashboard analytics of the current tenant
 * (KPIs and series by month, country and product). Backed by the same service that feeds the
 * main dashboard, so every consumer sees identical numbers.
 */
public interface ExportacaoIndicadoresPort {

    /**
     * Aggregates the tenant's exports. The tenant is resolved from the request-scoped context and
     * enforced by Row-Level Security.
     *
     * @param inicio   first day of the period (inclusive), {@code null} for no lower bound
     * @param fim      last day of the period (inclusive), {@code null} for no upper bound
     * @param paises   destination countries, {@code null} or empty for no restriction
     * @param produtos product ids, {@code null} or empty for no restriction
     * @param clientes customer ids, {@code null} or empty for no restriction
     */
    ResumoExportacoes resumo(LocalDate inicio, LocalDate fim, List<String> paises,
            List<UUID> produtos, List<UUID> clientes);

    /**
     * KPIs and series of the export analytics. Amounts are never {@code null} in the series;
     * KPI amounts may be {@code null} when the source has no value.
     */
    record ResumoExportacoes(
            BigDecimal totalExportacoes,
            BigDecimal totalEmbarcado,
            BigDecimal totalPendente,
            BigDecimal lucroEstimado,
            BigDecimal margemMedia,
            long contratosAtivos,
            List<PontoMes> porMes,
            List<PontoPais> porPais,
            List<PontoProduto> porProduto) {

        public ResumoExportacoes {
            porMes = porMes == null ? List.of() : List.copyOf(porMes);
            porPais = porPais == null ? List.of() : List.copyOf(porPais);
            porProduto = porProduto == null ? List.of() : List.copyOf(porProduto);
        }
    }

    record PontoMes(String mes, BigDecimal valor) {
    }

    record PontoPais(String pais, BigDecimal valor, BigDecimal percentual) {
    }

    record PontoProduto(String produto, BigDecimal valor) {
    }
}
