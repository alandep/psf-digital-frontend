package com.eip.modules.conhecimento.domain;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Artigos globais (somente leitura) e do Tenant, visualizacoes e avaliacoes do Tenant. */
public interface ConhecimentoPort {

    /** {@code global}: conteudo da plataforma (nao editavel pelo Tenant). */
    record Artigo(UUID id, boolean global, String tipo, String titulo, String resumo, String conteudo, String nivel,
            String autor, String tags, String videoUrl, String rota, String origem, long version, Instant atualizadoEm) {
    }

    record Gravacao(String tipo, String titulo, String resumo, String conteudo, String nivel, String autor, String tags,
            String videoUrl, String rota, String origem) {
    }

    record Estatistica(long views, double rating, long avaliacoes) {
    }

    List<Artigo> artigos(UUID org);

    Optional<Artigo> artigo(UUID org, UUID id);

    Map<UUID, Estatistica> estatisticas(UUID org);

    Optional<Integer> minhaNota(UUID org, UUID usuario, UUID artigo);

    void registrarVisualizacao(UUID org, UUID usuario, UUID artigo);

    void avaliar(UUID org, UUID usuario, UUID artigo, int nota);

    void inserir(UUID org, UUID id, Gravacao g, UUID usuario);

    boolean atualizar(UUID org, UUID id, Gravacao g, long versao);

    boolean remover(UUID org, UUID id);
}
