package com.eip.modules.crm.domain.port.out;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Leitura e gravacao do pipeline de oportunidades (tabela {@code oportunidade}, cliente do cadastro canonico). */
public interface OportunidadePipelinePort {

    record Linha(UUID id, String titulo, UUID clienteId, String clienteNome, BigDecimal valor, String moeda,
            Integer probabilidade, String estagio, LocalDate fechamentoPrevisto, UUID responsavelId, String responsavelNome,
            UUID produtoId, String produtoNome, String descricao, String motivoPerda, long version, Instant criadaEm,
            Instant atualizadaEm) {
    }

    record Gravacao(String titulo, UUID clienteId, BigDecimal valor, String moeda, int probabilidade, String estagio,
            LocalDate fechamentoPrevisto, UUID responsavelId, UUID produtoId, String descricao, String motivoPerda) {
    }

    record Opcao(UUID id, String nome, String codigo) {
    }

    List<Linha> listar(UUID org);

    Optional<Linha> porId(UUID org, UUID id);

    List<Opcao> clientes(UUID org);

    List<Opcao> usuarios(UUID org);

    List<Opcao> produtos(UUID org);

    boolean clienteExiste(UUID org, UUID id);

    boolean usuarioDoTenant(UUID org, UUID usuario);

    boolean produtoExiste(UUID org, UUID id);

    void inserir(UUID org, UUID id, Gravacao g, UUID usuario);

    boolean atualizar(UUID org, UUID id, Gravacao g, long versao);

    boolean remover(UUID org, UUID id);
}
