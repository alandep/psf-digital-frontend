package com.eip.modules.esg.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Leitura das operacoes de exportacao para o calculo ESG e persistencia das certificacoes ESG. */
public interface EsgPort {

    /**
     * Uma exportacao nao cancelada com o embarque mais recente. Massas em kg conforme a fonte: packing list (liquido),
     * BL (bruto), quantidade do embarque ou itens da exportacao. Documentos: presenca de invoice, packing list, BL e
     * certificado de exportacao vinculados.
     */
    record Operacao(UUID exportId, String referencia, String clienteNome, String destinoCodigo, String destinoNome,
            String produtoNome, String ncm, UUID produtoId, String modal, String portoOrigem, String portoDestino,
            BigDecimal pesoPackingKg, BigDecimal pesoBlKg, BigDecimal quantidadeEmbarque, String unidadeEmbarque,
            BigDecimal quantidadeItens, String unidadeItens, boolean temInvoice, boolean temPackingList, boolean temBl,
            boolean temCertificado, Instant criadaEm) {
    }

    record Certificacao(UUID id, String tipo, String emissor, String numero, LocalDate validoDe, LocalDate validoAte,
            UUID exportId, String exportReferencia, UUID produtoId, String produtoNome, String observacoes, long version,
            Instant criadaEm) {
    }

    record Gravacao(String tipo, String emissor, String numero, LocalDate validoDe, LocalDate validoAte, UUID exportId,
            UUID produtoId, String observacoes, String storageKey) {
    }

    record Opcao(UUID id, String nome, String codigo) {
    }

    List<Operacao> operacoes(UUID org);

    /** Produtos (ids) de cada exportacao, para casar certificacoes por produto. */
    List<UUID[]> produtosPorExportacao(UUID org);

    List<Certificacao> certificacoes(UUID org);

    Optional<Certificacao> certificacao(UUID org, UUID id);

    boolean numeroExiste(UUID org, String tipo, String numero, UUID excetoId);

    boolean exportacaoExiste(UUID org, UUID id);

    boolean produtoExiste(UUID org, UUID id);

    List<Opcao> exportacoes(UUID org);

    List<Opcao> produtos(UUID org);

    void inserir(UUID org, UUID id, Gravacao g, UUID usuario);

    boolean atualizar(UUID org, UUID id, Gravacao g, long versao);

    boolean remover(UUID org, UUID id);
}
