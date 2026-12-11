package com.eip.modules.lotes.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Persistencia de lotes e leitura da cadeia (exportacao, embarque, container, navio e documentos). */
public interface LotesPort {

    record Lote(UUID id, String numero, UUID produtoId, String produtoNome, String produtoDados, String safra, UUID armazemId,
            String armazemNome, String status, BigDecimal quantidade, BigDecimal reservado, BigDecimal exportado, String unidade,
            LocalDate vencimento, String paisDestino, String secao, String fileira, String posicao, String fazenda, String talhao,
            String produtor, LocalDate dataProducao, UUID clienteId, String clienteNome, UUID exportId, String exportReferencia,
            long versao, OffsetDateTime criadoEm, OffsetDateTime atualizadoEm) {
    }

    record Dados(UUID produtoId, String safra, UUID armazemId, BigDecimal quantidade, LocalDate vencimento, String paisDestino,
            String secao, String fileira, String posicao, String fazenda, String talhao, String produtor, LocalDate dataProducao) {
    }

    record Armazem(UUID id, String nome, String cidade, String uf, BigDecimal capacidadeT, boolean ativo) {
    }

    record Movimento(UUID id, UUID loteId, String tipo, String deStatus, String paraStatus, BigDecimal quantidade, UUID usuarioId,
            String usuarioNome, String notas, OffsetDateTime em) {
    }

    record Inspecao(UUID id, UUID loteId, BigDecimal umidade, BigDecimal impureza, BigDecimal proteina, BigDecimal ph, BigDecimal pesoHl,
            BigDecimal temperatura, String cor, String odor, boolean pragas, String laudo, String inspetor, OffsetDateTime em) {
    }

    record Evento(UUID id, UUID loteId, String tipo, String titulo, String descricao, OffsetDateTime data, String local, String responsavel,
            String observacoes) {
    }

    /** Cadeia logistica e documental vinculada a exportacao do lote. */
    record Cadeia(String embarqueStatus, String booking, LocalDate etd, LocalDate eta, LocalDate ata, String portoOrigem, String portoDestino,
            String navio, String container, String invoice, LocalDate invoiceData, String invoiceStatus, String packingList,
            LocalDate packingData, String packingStatus, String due, LocalDate dueData, String dueStatus, String bl, LocalDate blData,
            String blStatus, OffsetDateTime exportEmbarcadaEm, List<Map<String, Object>> certificados) {
    }

    record Produto(UUID id, String nome, String dados) {
    }

    List<Lote> listar(UUID org);

    Optional<Lote> porId(UUID org, UUID id);

    String proximoNumero(UUID org, int ano);

    void inserir(UUID org, UUID id, String numero, Dados d, String unidade, UUID usuario);

    void atualizarDados(UUID org, UUID id, Dados d);

    /** Atualiza status/quantidades com controle otimista; devolve linhas afetadas. */
    int atualizarEstoque(UUID org, UUID id, long versao, String status, BigDecimal reservado, BigDecimal exportado);

    void vincularExportacao(UUID org, UUID id, UUID exportId, UUID clienteId, String paisDestino);

    void registrarMovimento(UUID org, UUID lote, String tipo, String de, String para, BigDecimal qtd, UUID usuario, String nome, String notas);

    List<Movimento> movimentos(UUID org, UUID lote);

    List<Inspecao> inspecoes(UUID org, UUID lote);

    Map<UUID, Inspecao> ultimasInspecoes(UUID org);

    void inserirInspecao(UUID org, Inspecao i);

    List<Evento> eventos(UUID org, UUID lote);

    void inserirEvento(UUID org, Evento e, UUID usuario);

    List<Armazem> armazens(UUID org);

    Optional<Armazem> armazem(UUID org, UUID id);

    UUID inserirArmazem(UUID org, String nome, String cidade, String uf, BigDecimal capacidade);

    void ativarArmazem(UUID org, UUID id, boolean ativo);

    List<Produto> produtos(UUID org);

    Optional<Produto> produto(UUID org, UUID id);

    Optional<Cadeia> cadeia(UUID org, UUID exportId, String numeroLote);

    Optional<Map<String, Object>> exportacao(UUID org, UUID exportId);

    /** Destinos das exportacoes ja feitas com o produto (pais -> quantidade de exportacoes). */
    Map<String, Long> destinosDoProduto(UUID org, UUID produtoId);
}
