package com.eip.modules.compliance.domain.port.out;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Outbound port da tela Due Diligence sobre {@code screening} (V11 + V83), {@code screening_verificacao} (V84),
 * {@code screening_historico} e {@code screening_arquivo} (V92). Filtra {@code organization_id} explicitamente.
 */
public interface DueDiligencePort {

    record Linha(UUID id, String entidadeNome, String tipoPessoa, String pais, String paisNome, String documento,
            String tipoScreening, String status, String risco, UUID analistaId, String analistaNome,
            Instant criadoEm, LocalDate prazoSla, String resolucao, String justificativa, Instant resolvidoEm,
            String resolvidoPorNome, long version) {
    }

    record Gravacao(String entidadeNome, String entidadeTipoLegado, String tipoPessoa, String pais, String documento,
            String tipoScreening, String risco, UUID analistaId, LocalDate prazoSla) {
    }

    record VerificacaoCadastral(String tipo, String status, String motivo, Instant verificadoEm) {
    }

    record Evento(UUID id, String evento, String detalhes, String usuarioNome, Instant ocorridoEm) {
    }

    record Arquivo(UUID id, UUID screeningId, String storageKey, String nome, String contentType, long tamanhoBytes,
            Instant enviadoEm) {
    }

    /** Entidade cadastrada no Tenant (cliente/importador, transportadora ou empresa propria). */
    record Entidade(String id, String origem, String nome, String tipoPessoa, String pais, String documento) {
    }

    record Opcao(UUID id, String nome) {
    }

    List<Linha> listar(UUID org);

    Optional<Linha> porId(UUID org, UUID id);

    void inserir(UUID org, UUID id, Gravacao g, Instant criadoEm);

    void atualizarAvaliacao(UUID org, UUID id, String risco, String resumo);

    /** Resolucao APROVAR/REJEITAR: status CONCLUIDO. {@code false} quando a versao diverge. */
    boolean resolver(UUID org, UUID id, String resolucao, String justificativa, UUID usuario, long versao);

    /** Escalada: mantem aberto (EM_ANALISE) e opcionalmente troca o analista. */
    boolean escalar(UUID org, UUID id, UUID analistaId, long versao);

    void registrarVerificacao(UUID org, UUID screeningId, String tipo, String status, String motivo, UUID usuario);

    List<VerificacaoCadastral> verificacoes(UUID org, UUID screeningId);

    void registrarEvento(UUID org, UUID screeningId, String evento, String detalhesJson, UUID usuario);

    List<Evento> historico(UUID org, UUID screeningId);

    void inserirArquivo(UUID org, Arquivo a, UUID usuario);

    List<Arquivo> arquivos(UUID org, UUID screeningId);

    Optional<Arquivo> arquivo(UUID org, UUID screeningId, UUID arquivoId);

    List<Entidade> entidades(UUID org);

    List<Opcao> analistas(UUID org);

    boolean usuarioDoTenant(UUID org, UUID usuario);

    String nomePais(String codigo);
}
