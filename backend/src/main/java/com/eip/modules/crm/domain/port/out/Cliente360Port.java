package com.eip.modules.crm.domain.port.out;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Outbound port de Clientes — Visao 360 sobre o cadastro canonico {@code customer} (V3, V26, V94), com leitura
 * somente consulta das exportacoes, pagamentos, screenings e oportunidades do mesmo Tenant.
 */
public interface Cliente360Port {

    record Linha(UUID id, String razaoSocial, String nomeFantasia, String documento, String paisCodigo,
            String paisNome, String cidade, String endereco, String segmento, String contatoNome, String contatoEmail,
            String contatoTelefone, String website, String observacoes, String status, long version,
            Instant criadoEm, Instant atualizadoEm) {
    }

    /** Agregados de um cliente calculados sobre os dados reais do Tenant. */
    record Agregado(UUID clienteId, BigDecimal receitaUsd, long exportacoesAtivas, long exportacoesTotal,
            long recebimentosVencidos, String riscoScreening, Instant ultimaInteracao, long oportunidadesAbertas,
            BigDecimal pipelineUsd) {
    }

    record Gravacao(String razaoSocial, String nomeFantasia, String documento, String paisCodigo, String cidade,
            String endereco, String segmento, String contatoNome, String contatoEmail, String contatoTelefone,
            String website, String observacoes, String status) {
    }

    record Exportacao(UUID id, String referencia, String status, BigDecimal valor, String moeda, String destino,
            Instant criadaEm) {
    }

    record Interacao(UUID id, String tipo, String descricao, Instant ocorridoEm, String usuarioNome) {
    }

    record Oportunidade(UUID id, String titulo, String estagio, BigDecimal valor, String moeda, Integer probabilidade,
            LocalDate fechamentoPrevisto) {
    }

    List<Linha> listar(UUID org);

    Optional<Linha> porId(UUID org, UUID id);

    /** Agregados de todos os clientes do Tenant (uma consulta por fonte). Data de referencia injetada. */
    List<Agregado> agregados(UUID org, LocalDate hoje);

    boolean documentoExiste(UUID org, String documentoDigitos, UUID excetoId);

    void inserir(UUID org, UUID id, Gravacao g, UUID usuario);

    boolean atualizar(UUID org, UUID id, Gravacao g, long versao);

    List<Exportacao> exportacoes(UUID org, UUID clienteId, int limite);

    List<Interacao> interacoes(UUID org, UUID clienteId, int limite);

    void inserirInteracao(UUID org, UUID clienteId, String tipo, String descricao, Instant ocorridoEm, UUID usuario);

    List<Oportunidade> oportunidades(UUID org, UUID clienteId);

    Optional<String> paisPorNomeOuCodigo(String valor);
}
