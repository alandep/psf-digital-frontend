package com.eip.modules.bi.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.eip.modules.ai.domain.port.in.AnalyzeUseCase;
import com.eip.modules.bi.domain.model.CatalogoMetricas;

/** Gerador de dashboards: so metricas do catalogo, tipos compativeis e fallback local sem IA (Requisito 33). */
class GeradorDashboardServiceTest {

    private static AnalyzeUseCase ia(String saida) {
        return new AnalyzeUseCase() {
            @Override
            public AnalysisView analyze(AnalyzeCommand cmd) {
                if (saida == null) {
                    throw new IllegalStateException("indisponivel");
                }
                return new AnalysisView("CHAT", saida, "mock", "mock", 1, 1, 0);
            }

            @Override
            public JobView analyzeAsync(AnalyzeCommand cmd) {
                return new JobView(UUID.randomUUID(), "DONE");
            }

            @Override
            public JobView jobStatus(UUID jobId) {
                return new JobView(jobId, "DONE");
            }
        };
    }

    private static GeradorDashboardService gerador(String saida) {
        return new GeradorDashboardService(ia(saida), new MetricaCatalogService());
    }

    @Test
    void descartaMetricaForaDoCatalogoECorrigeTipo() {
        String json = "Aqui está: {\"nome\":\"Painel\",\"colunas\":5,\"widgets\":["
                + "{\"tipo\":\"MAPA\",\"titulo\":\"Volume\",\"metricCode\":\"EXPORTACOES_VOLUME\",\"largura\":9},"
                + "{\"tipo\":\"KPI\",\"metricCode\":\"DROP TABLE\"}]}";
        var r = gerador(json).gerar("painel de exportacoes");
        assertThat(r.origem()).isEqualTo("IA");
        assertThat(r.colunas()).isEqualTo(3);
        assertThat(r.widgets()).hasSize(1);
        assertThat(r.widgets().get(0).tipo()).isEqualTo("KPI");
        assertThat(r.widgets().get(0).largura()).isEqualTo(3);
        assertThat(r.avisos()).anyMatch(a -> a.contains("fora do cat"));
    }

    @Test
    void semIaUsaModeloMaisAderente() {
        var r = gerador(null).gerar("quero ver frete, atraso e embarques");
        assertThat(r.origem()).isEqualTo("MODELO");
        assertThat(r.nome()).contains("Log");
    }

    @Test
    void exemplosUsamSomenteMetricasDoCatalogo() {
        var g = gerador(null);
        assertThat(g.exemplos()).hasSize(5);
        g.exemplos().forEach(e -> e.rascunho().widgets().forEach(w -> {
            var m = CatalogoMetricas.porCodigo(w.metricCode());
            assertThat(m).as(w.metricCode()).isPresent();
            assertThat(m.get().compativelCom(com.eip.modules.bi.domain.model.TipoWidgetBi.valueOf(w.tipo()))).isTrue();
        }));
    }
}
