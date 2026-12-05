package com.eip.modules.compliance.domain.port.out;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Outbound port dos planos de acao da licenca e das evidencias ({@code licenca_plano_acao} e
 * {@code licenca_plano_acao_evidencia}, V72). Todos os metodos filtram o Tenant.
 */
public interface LicencaPlanoAcaoPort {

    record Plano(UUID id, UUID licencaId, String titulo, String descricao, UUID responsavelId,
            String responsavelNome, LocalDate prazo, String prioridade, String status, long version) {
    }

    record Gravacao(String titulo, String descricao, UUID responsavelId, LocalDate prazo, String prioridade,
            String status) {
    }

    record Evidencia(UUID id, UUID planoId, String storageKey, String nome, String contentType, long tamanhoBytes,
            UUID enviadoPor, Instant enviadoEm) {
    }

    List<Plano> listar(UUID org, UUID licencaId);

    Optional<Plano> porId(UUID org, UUID licencaId, UUID planoId);

    void inserir(UUID org, UUID licencaId, UUID id, Gravacao g, UUID usuario);

    /** {@code false} quando a {@code version} diverge ou o plano nao existe. */
    boolean atualizar(UUID org, UUID licencaId, UUID id, Gravacao g, long versaoEsperada);

    void inserirEvidencia(UUID org, Evidencia e);

    List<Evidencia> evidencias(UUID org, UUID planoId);
}
