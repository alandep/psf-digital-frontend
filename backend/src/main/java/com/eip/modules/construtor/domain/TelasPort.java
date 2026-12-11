package com.eip.modules.construtor.domain;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Outbound port das telas geradas e seus registros (V93). Sempre filtra o Tenant explicitamente, alem da RLS. */
public interface TelasPort {

    record Tela(UUID id, String nome, String descricao, String icone, String definicaoJson, String status,
            String origem, long version, String criadoPorNome, Instant criadoEm, Instant atualizadoEm,
            long totalRegistros) {
    }

    record Registro(UUID id, UUID telaId, String dadosJson, long version, String criadoPorNome, Instant criadoEm,
            Instant atualizadoEm) {
    }

    /** Opcao de combo de um cadastro do EIP: valor gravado, nome exibido e codigo auxiliar. */
    record Opcao(String value, String nome, String codigo) {
    }

    List<Tela> listar(UUID org);

    Optional<Tela> porId(UUID org, UUID id);

    boolean nomeExiste(UUID org, String nome, UUID excetoId);

    void inserir(UUID org, UUID id, String nome, String descricao, String icone, String definicaoJson, String status,
            String origem, UUID usuario);

    boolean atualizar(UUID org, UUID id, String nome, String descricao, String icone, String definicaoJson,
            String status, long versao);

    boolean remover(UUID org, UUID id);

    List<Registro> registros(UUID org, UUID telaId, String busca, int offset, int limite);

    long contarRegistros(UUID org, UUID telaId, String busca);

    Optional<Registro> registro(UUID org, UUID telaId, UUID id);

    void inserirRegistro(UUID org, UUID telaId, UUID id, String dadosJson, UUID usuario);

    boolean atualizarRegistro(UUID org, UUID telaId, UUID id, String dadosJson, UUID usuario, long versao);

    boolean removerRegistro(UUID org, UUID telaId, UUID id);

    /** Opcoes dos cadastros guardados no banco do Tenant (pais e global). Max 500, com busca opcional. */
    List<Opcao> opcoes(UUID org, DefinicaoTela.FonteReferencia fonte, String busca);

    boolean existe(UUID org, DefinicaoTela.FonteReferencia fonte, String valor);
}
