package com.eip.modules.export.domain.port.out;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Catalogo de produtos sobre a tabela {@code product} (colunas de regra + {@code dados} jsonb com o restante). */
public interface CatalogoProdutoPort {

    record Linha(UUID id, String codigo, String nome, String descricao, String ncm, String hs, String commodity, String nomeCientifico,
            String paisOrigem, String unidade, BigDecimal preco, String moeda, String status, boolean iaGerado, Integer iaConfianca,
            String dados, long versao, OffsetDateTime criadoEm, OffsetDateTime atualizadoEm, UUID criadoPor) {
    }

    record Chaves(String codigo, String nome, String descricao, String ncm, String hs, String commodity, String nomeCientifico,
            String paisOrigem, String unidade, BigDecimal preco, String moeda, String status, boolean iaGerado, Integer iaConfianca) {
    }

    record Versao(long versao, String resumo, String campos, OffsetDateTime em, UUID por) {
    }

    List<Linha> listar(UUID org, String busca, String status);

    Optional<Linha> porId(UUID org, UUID id);

    boolean codigoEmUso(UUID org, String codigo, UUID ignorar);

    void inserir(UUID org, UUID id, Chaves c, String dados, UUID usuario);

    /** Atualiza com controle otimista; devolve as linhas afetadas (0 = versao desatualizada). */
    int atualizar(UUID org, UUID id, long versaoEsperada, Chaves c, String dados);

    void registrarVersao(UUID org, UUID produto, long versao, String resumo, String campos, String snapshot, UUID usuario);

    List<Versao> versoes(UUID org, UUID produto);

    /** Uso em itens de exportacao e lotes (impede exclusao fisica). */
    long usos(UUID org, UUID id);

    void excluirLogico(UUID org, UUID id);

    Map<String, Long> destinosExportados(UUID org, UUID produto);
}
