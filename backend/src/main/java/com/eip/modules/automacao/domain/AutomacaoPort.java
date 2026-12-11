package com.eip.modules.automacao.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Outbound port das automacoes (V96) e da leitura somente consulta dos fatos do EIP. */
public interface AutomacaoPort {

    record Regra(UUID id, String nome, String descricao, String categoria, String prioridade, String gatilhoJson,
            String condicaoJson, String acoesJson, String status, int falhasConsecutivas, String webhookTokenHash,
            Instant ultimaExecucao, long totalExecucoes, long totalSucessos, long version, String criadoPorNome,
            Instant criadoEm, Instant atualizadoEm, Instant proximaExecucao) {
    }

    record Gravacao(String nome, String descricao, String categoria, String prioridade, String gatilhoJson,
            String condicaoJson, String acoesJson, String status) {
    }

    record Execucao(UUID id, UUID regraId, String regraNome, String categoria, String gatilho, String origem,
            String status, Instant iniciadoEm, long duracaoMs, int entidades, String resultado, String erro) {
    }

    record NovaExecucao(UUID regraId, String origem, String status, Instant iniciadoEm, long duracaoMs, int entidades,
            String resultado, String erro, String detalhesJson) {
    }

    /** Entidade que satisfaz a condicao: chave estavel (dedupe), rotulo exibido e detalhe. */
    record Alvo(String chave, String rotulo, String detalhe) {
    }

    /** Entrada de agenda vencida (sem RLS: so ids e horario). */
    record Agendada(UUID regraId, UUID organizationId, Instant proximaExecucao) {
    }

    List<Regra> listar(UUID org);

    Optional<Regra> porId(UUID org, UUID id);

    boolean nomeExiste(UUID org, String nome, UUID excetoId);

    void inserir(UUID org, UUID id, Gravacao g, UUID usuario);

    boolean atualizar(UUID org, UUID id, Gravacao g, long versao);

    boolean definirStatus(UUID org, UUID id, String status);

    void definirWebhookToken(UUID org, UUID id, String hash);

    boolean remover(UUID org, UUID id);

    void registrarResultado(UUID org, UUID id, boolean sucesso, Instant quando, int limiteFalhas);

    UUID inserirExecucao(UUID org, NovaExecucao e);

    List<Execucao> execucoes(UUID org, UUID regraId, String status, Instant desde, int offset, int limite);

    long contarExecucoes(UUID org, UUID regraId, String status, Instant desde);

    /** Total, sucessos, falhas e duracao media de execucoes a partir de {@code desde} (nulo = todas). */
    Map<String, Number> estatisticas(UUID org, Instant desde);

    /** Filtra os alvos que ainda nao dispararam para a regra e registra os novos. */
    List<Alvo> novosAlvos(UUID org, UUID regraId, List<Alvo> alvos);

    // ------------------------------------------------------------ agenda (sem RLS)

    void agendar(UUID org, UUID regraId, Instant proxima);

    void desagendar(UUID regraId);

    List<Agendada> vencidas(Instant agora, int limite);

    /** Reserva a execucao (lease) com UPDATE condicional; {@code false} se outra instancia pegou antes. */
    boolean reservar(UUID regraId, Instant esperado, Instant lease);

    Optional<UUID> organizacaoDaRegra(UUID regraId);

    // ------------------------------------------------------------ fatos e acoes

    List<Alvo> avaliar(UUID org, String fato, Map<String, Integer> parametros, LocalDate hoje);

    void notificar(UUID org, String tipo, String prioridade, String categoria, String titulo, String mensagem);
}
