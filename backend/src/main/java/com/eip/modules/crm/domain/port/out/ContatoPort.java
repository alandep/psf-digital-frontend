package com.eip.modules.crm.domain.port.out;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Persistencia dos contatos de clientes ({@code cliente_contato}) e leitura dos contatos principais de {@code customer}. */
public interface ContatoPort {

    /** {@code origem} CONTATO (editavel) ou CLIENTE (contato principal do cadastro do cliente, somente leitura aqui). */
    record Linha(UUID id, String origem, UUID clienteId, String clienteNome, String clientePais, String nome, String email,
            String telefone, String cargo, String departamento, boolean principal, String status, String observacoes,
            long version, Instant atualizadoEm) {
    }

    record Gravacao(UUID clienteId, String nome, String email, String telefone, String cargo, String departamento,
            boolean principal, String status, String observacoes) {
    }

    record ClienteRef(UUID id, String nome, String documento, String paisCodigo) {
    }

    List<Linha> listar(UUID org);

    Optional<Linha> porId(UUID org, UUID id);

    Optional<ClienteRef> cliente(UUID org, UUID clienteId);

    List<ClienteRef> clientes(UUID org);

    boolean emailExiste(UUID org, UUID clienteId, String email, UUID excetoId);

    void inserir(UUID org, UUID id, Gravacao g, UUID usuario);

    boolean atualizar(UUID org, UUID id, Gravacao g, long versao);

    /** Desmarca {@code principal} dos demais contatos do cliente. */
    void limparPrincipal(UUID org, UUID clienteId, UUID excetoId);

    boolean remover(UUID org, UUID id);
}
