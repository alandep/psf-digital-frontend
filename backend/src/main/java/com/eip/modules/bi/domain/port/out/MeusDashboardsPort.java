package com.eip.modules.bi.domain.port.out;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Outbound port de Criar Dashboard / Meus Dashboards / Compartilhados sobre {@code dashboard} e
 * {@code dashboard_widget} (V14, V90, V91, V95). Sempre filtra {@code organization_id} (Tenant) explicitamente, alem
 * da RLS: cada cliente so ve os proprios dashboards e os compartilhados do mesmo Tenant.
 */
public interface MeusDashboardsPort {

    String LEITURA = "LEITURA";
    String EDICAO = "EDICAO";

    record WidgetLinha(UUID id, String tipo, String titulo, String metricCode, int posicao, int largura,
            Map<String, String> parametros) {
    }

    record DashboardLinha(UUID id, UUID userId, String donoNome, String nome, String descricao, int colunas,
            boolean compartilhado, String permissao, Instant compartilhadoEm, boolean padrao, long version,
            Instant criadoEm, Instant atualizadoEm, List<WidgetLinha> widgets) {
    }

    record Gravacao(String nome, String descricao, int colunas, boolean compartilhado, String permissao,
            List<WidgetLinha> widgets) {
    }

    /** Dashboards do usuario e compartilhados do Tenant, mais recentes primeiro. */
    List<DashboardLinha> listar(UUID org, UUID usuario);

    Optional<DashboardLinha> porId(UUID org, UUID id);

    void inserir(UUID org, UUID usuario, UUID id, Gravacao g);

    /** @return {@code false} quando a {@code version} diverge. */
    boolean atualizar(UUID org, UUID id, Gravacao g, long versaoEsperada);

    /** Encerra o compartilhamento (mantem o dashboard do dono). */
    boolean descompartilhar(UUID org, UUID id);

    boolean remover(UUID org, UUID id);
}
