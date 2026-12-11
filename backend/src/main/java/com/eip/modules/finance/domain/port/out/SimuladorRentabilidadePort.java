package com.eip.modules.finance.domain.port.out;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Persistencia de simulacoes e cenarios de rentabilidade e leitura do historico real de exportacoes do Tenant. */
public interface SimuladorRentabilidadePort {

    /** Uma exportacao real com seus custos de embarque, para calcular proporcoes historicas de custo. */
    record Historico(UUID productId, String pais, String moeda, BigDecimal valor, BigDecimal custoTotal, BigDecimal frete,
            BigDecimal seguro, BigDecimal portuario, String moedaEmbarque) {
    }

    record Produto(UUID id, String nome, String ncm, BigDecimal impostoExportacaoPct) {
    }

    record Simulacao(UUID id, UUID productId, String produto, String pais, BigDecimal volume, String unidade, String moeda,
            BigDecimal cambio, BigDecimal receita, BigDecimal custoTotal, BigDecimal margem, BigDecimal margemPct,
            String entradaJson, String resultadoJson, OffsetDateTime criadoEm) {
    }

    record Cenario(UUID id, String nome, String tipo, String descricao, UUID productId, String produto, String pais,
            BigDecimal volume, BigDecimal preco, String moeda, BigDecimal cambio, BigDecimal frete, BigDecimal custoProduto,
            BigDecimal outros, BigDecimal receita, BigDecimal custoTotal, BigDecimal margem, BigDecimal margemPct,
            String risco, long versao, String criadoPorNome, OffsetDateTime criadoEm) {
    }

    List<Historico> historico(UUID org);

    Optional<Produto> produto(UUID org, UUID id);

    void salvarSimulacao(UUID org, Simulacao s, UUID usuario);

    List<Simulacao> simulacoes(UUID org, int limite);

    List<Cenario> cenarios(UUID org);

    Optional<Cenario> cenario(UUID org, UUID id);

    void inserirCenario(UUID org, Cenario c, UUID usuario);

    /** @return linhas alteradas (0 = versao divergente) */
    int atualizarCenario(UUID org, Cenario c);

    void excluirCenario(UUID org, UUID id);
}
