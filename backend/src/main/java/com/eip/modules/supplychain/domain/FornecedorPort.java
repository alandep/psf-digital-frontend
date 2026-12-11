package com.eip.modules.supplychain.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Persistencia de fornecedores, avaliacoes (auditoria + entregas) e leitura do screening de compliance por documento. */
public interface FornecedorPort {

    record Linha(UUID id, String razaoSocial, String nomeFantasia, String documento, String paisCodigo, String paisNome,
            String cidade, String categoria, String status, String contatoNome, String email, String telefone,
            String website, int contratosAtivos, String observacoes, long version, Instant criadoEm) {
    }

    /** Agregados das avaliacoes: ultima auditoria e entregas dos ultimos 12 meses; risco do screening mais recente. */
    record Indicadores(UUID fornecedorId, LocalDate ultimaAuditoria, Integer ultimaNota, long entregasTotal,
            long entregasNoPrazo, String riscoScreening) {
    }

    record Avaliacao(UUID id, LocalDate dataAuditoria, int nota, int entregasTotal, int entregasNoPrazo,
            String observacoes, String usuarioNome, Instant criadaEm) {
    }

    record Gravacao(String razaoSocial, String nomeFantasia, String documento, String documentoChave, String paisCodigo,
            String cidade, String categoria, String status, String contatoNome, String email, String telefone,
            String website, int contratosAtivos, String observacoes) {
    }

    List<Linha> listar(UUID org);

    Optional<Linha> porId(UUID org, UUID id);

    List<Indicadores> indicadores(UUID org, LocalDate desde);

    List<Avaliacao> avaliacoes(UUID org, UUID fornecedorId);

    boolean documentoExiste(UUID org, String chave, UUID excetoId);

    Optional<String> paisPorNomeOuCodigo(String valor);

    void inserir(UUID org, UUID id, Gravacao g, UUID usuario);

    boolean atualizar(UUID org, UUID id, Gravacao g, long versao);

    void inserirAvaliacao(UUID org, UUID fornecedorId, LocalDate data, int nota, int total, int noPrazo, String obs,
            UUID usuario);

    boolean remover(UUID org, UUID id);
}
