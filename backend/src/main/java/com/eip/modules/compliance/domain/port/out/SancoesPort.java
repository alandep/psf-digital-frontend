package com.eip.modules.compliance.domain.port.out;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.eip.modules.compliance.domain.sancoes.EntradaListaSancao;

/**
 * Outbound port de Sancoes (V85 a V89, V92): listas, entradas, verificacoes, historico e arquivos importados. Todos
 * os metodos recebem o Tenant e filtram {@code organization_id} explicitamente, alem da RLS.
 */
public interface SancoesPort {

    record Lista(UUID id, String codigo, String nome, String origem, String fonteUrl, Instant ultimaAtualizacao,
            boolean ativa, long totalEntradas, long version) {
    }

    /** Entrada persistida com a lista de origem; {@code atualizadaEm} decide se uma decisao anterior vale. */
    record Entrada(UUID id, UUID listaId, String listaNome, EntradaListaSancao entrada, Instant atualizadaEm) {
    }

    record NovaVerificacao(String entidadeNome, String entidadeDocumento, String entidadePais, String entidadeTipo,
            UUID listaId, UUID entradaId, UUID screeningId, double similaridade, String status) {
    }

    record Verificacao(UUID id, String entidadeNome, String entidadeDocumento, String entidadePais,
            String entidadeTipo, UUID listaId, String listaNome, UUID entradaId, String entradaNome,
            String entradaMotivo, UUID screeningId, double similaridade, String status, Instant verificadoEm,
            String decididoPorNome, Instant decididoEm, String justificativa, long version) {
    }

    /** Decisao FALSO_POSITIVO anterior de uma entidade sobre uma entrada. */
    record Decisao(UUID entradaId, String status, Instant decididoEm) {
    }

    record Evento(UUID id, String evento, String origem, Integer numeroEntradas, String hashArquivo, String detalhes,
            String usuarioNome, Instant ocorridoEm) {
    }

    List<Lista> listas(UUID org);

    Optional<Lista> lista(UUID org, UUID id);

    boolean listaExiste(UUID org, String codigo, String nome, UUID excetoId);

    void inserirLista(UUID org, UUID id, String codigo, String nome, String origem, String fonteUrl, boolean ativa,
            UUID usuario);

    boolean atualizarLista(UUID org, UUID id, String nome, String fonteUrl, boolean ativa, long versaoEsperada);

    /** Marca a data da ultima atualizacao (importacao ou leitura da fonte). */
    void tocarLista(UUID org, UUID id, Instant quando);

    /** Entradas das listas ativas do Tenant. */
    List<Entrada> entradasAtivas(UUID org);

    /** Insere ou atualiza (mesmo nome normalizado, tipo e identificadores) as entradas da lista. */
    int upsertEntradas(UUID org, UUID listaId, List<EntradaListaSancao> entradas);

    void inserirArquivo(UUID org, UUID listaId, String storageKey, String nome, String contentType, long tamanho,
            String hash, int importadas, int rejeitadas, UUID usuario);

    void registrarEvento(UUID org, UUID listaId, UUID verificacaoId, String evento, String origem,
            Integer numeroEntradas, String hash, String detalhesJson, UUID usuario);

    List<Evento> historicoLista(UUID org, UUID listaId);

    List<Evento> historicoVerificacao(UUID org, UUID verificacaoId);

    UUID inserirVerificacao(UUID org, NovaVerificacao v, UUID usuario);

    /** Verificacao mais recente por (entidade, documento, entrada). */
    List<Verificacao> verificacoesRecentes(UUID org);

    Optional<Verificacao> verificacao(UUID org, UUID id);

    List<Verificacao> porScreening(UUID org, UUID screeningId);

    List<Decisao> decisoesFalsoPositivo(UUID org, String nomeNormalizado, String documento);

    boolean decidir(UUID org, UUID id, String status, String justificativa, UUID usuario, long versaoEsperada);
}
