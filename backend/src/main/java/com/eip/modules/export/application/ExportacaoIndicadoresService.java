package com.eip.modules.export.application;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.eip.modules.export.api.ExportacaoIndicadoresPort;
import com.eip.modules.export.domain.port.in.DashboardAnalyticsUseCase;
import com.eip.modules.export.domain.port.in.DashboardAnalyticsUseCase.DashboardAnalyticsView;
import com.eip.modules.export.domain.port.in.DashboardAnalyticsUseCase.DashboardQuery;
import com.eip.modules.export.domain.port.in.DashboardAnalyticsUseCase.KpisView;

import lombok.RequiredArgsConstructor;

/**
 * Implements {@link ExportacaoIndicadoresPort} by delegating to
 * {@link DashboardAnalyticsUseCase#analytics(DashboardQuery)}, so no calculation is duplicated.
 * The inclusive day range becomes the half-open UTC interval {@code [inicio, fim + 1 day)}
 * expected by the analytics query.
 */
@Service
@RequiredArgsConstructor
public class ExportacaoIndicadoresService implements ExportacaoIndicadoresPort {

    private final DashboardAnalyticsUseCase analytics;

    @Override
    @Transactional(readOnly = true)
    public ResumoExportacoes resumo(LocalDate inicio, LocalDate fim, List<String> paises,
            List<UUID> produtos, List<UUID> clientes) {
        OffsetDateTime de = inicio == null ? null : inicio.atStartOfDay().atOffset(ZoneOffset.UTC);
        OffsetDateTime ate = fim == null ? null : fim.plusDays(1).atStartOfDay().atOffset(ZoneOffset.UTC);
        DashboardAnalyticsView v = analytics.analytics(new DashboardQuery(de, ate, paises, produtos, clientes));
        KpisView k = v.kpis();
        return new ResumoExportacoes(
                k.totalExportacoes(),
                k.totalEmbarcado(),
                k.totalPendente(),
                k.lucroEstimado(),
                k.margemMedia(),
                k.contratosAtivos(),
                v.exportacoesPorMes().stream().map(m -> new PontoMes(m.mes(), m.valor())).toList(),
                v.exportacoesPorPais().stream()
                        .map(p -> new PontoPais(p.pais(), p.valor(), p.percentual())).toList(),
                v.exportacoesPorProduto().stream()
                        .map(p -> new PontoProduto(p.produto(), p.valor())).toList());
    }
}
