package com.eip.modules.marketplace.domain;

import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Leitura do estado das integracoes do Tenant e gravacao de interesse e avaliacoes de conectores. */
public interface MarketplacePort {

    /** Ultimo teste do provedor: {@code status} do modulo integration (CONNECTED, ERROR...). */
    record StatusIntegracao(String provedor, boolean credencial, String status, Instant testadoEm, String mensagem) {
    }

    record Avaliacao(double media, long total) {
    }

    Map<String, StatusIntegracao> integracoes(UUID org);

    /** Media e total de avaliacoes por conector, entre todos os Tenants. */
    Map<String, Avaliacao> avaliacoes();

    Map<String, Integer> minhasNotas(UUID org, UUID usuario);

    void avaliar(UUID org, UUID usuario, String conector, int nota);

    Set<String> interesses(UUID org);

    void registrarInteresse(UUID org, UUID usuario, String conector, boolean interesse);

    /** Sinais para recomendacao: o Tenant tem exportacoes? produtos agropecuarios (NCM 01-24)? */
    boolean temExportacoes(UUID org);

    boolean temProdutosAgro(UUID org);
}
