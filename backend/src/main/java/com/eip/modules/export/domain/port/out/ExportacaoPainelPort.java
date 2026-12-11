package com.eip.modules.export.domain.port.out;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Leitura consolidada das exportacoes para a tela Gerenciar Exportacoes: cabecalho, itens, embarque, documentos
 * aduaneiros e ultimo teste da integracao Siscomex. Tambem grava os detalhes de tela ({@code export_detalhe}).
 */
public interface ExportacaoPainelPort {

    record Linha(UUID id, String referencia, String status, String pais, String incoterm, String moeda,
            BigDecimal valor, BigDecimal custo, boolean embarcada, OffsetDateTime embarcadaEm,
            OffsetDateTime criadaEm, OffsetDateTime atualizadaEm, UUID clienteId, String cliente,
            String clientePais, String origem, String dadosJson) {
    }

    record Item(UUID exportId, UUID produtoId, String descricao, String produto, String ncm, BigDecimal quantidade,
            BigDecimal precoUnitario, String unidade) {
    }

    record Embarque(UUID exportId, String status, LocalDate etd, LocalDate eta, LocalDate etaOriginal,
            LocalDate ata, String portoOrigem, String portoDestino, String navio, String booking) {
    }

    record Documentos(UUID exportId, String dueStatus, String dueNumero, int invoices, int packingLists, int bls,
            List<String> certificadosValidos, int certificadosVencidos) {
    }

    record Exigencia(String pais, String ncmPrefixo, String tipo, String orgao) {
    }

    record Siscomex(String status, OffsetDateTime testadoEm, Integer latenciaMs) {
    }

    record Ref(UUID id, String nome, String extra) {
    }

    List<Linha> exportacoes(UUID org, int limite);

    Optional<Linha> exportacao(UUID org, UUID id);

    List<Item> itens(UUID org, Collection<UUID> exportIds);

    Map<UUID, Embarque> embarques(UUID org, Collection<UUID> exportIds);

    Map<UUID, Documentos> documentos(UUID org, Collection<UUID> exportIds);

    /** Certificados obrigatorios (catalogo global + do tenant). */
    List<Exigencia> exigenciasObrigatorias(UUID org);

    Optional<Siscomex> ultimoTesteSiscomex(UUID org);

    /** Troca o importador antes da edicao do agregado (o comando de edicao nao o carrega). */
    void atualizarCliente(UUID org, UUID exportId, UUID clienteId);

    void salvarDetalhe(UUID org, UUID exportId, String dadosJson, String origem, UUID usuario);

    List<Ref> clientes(UUID org);

    List<Ref> produtos(UUID org);
}
