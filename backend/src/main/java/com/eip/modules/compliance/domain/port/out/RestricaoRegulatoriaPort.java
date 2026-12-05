package com.eip.modules.compliance.domain.port.out;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Outbound port das restricoes regulatorias ({@code restricao_regulatoria}, V71): cadastro e encerramento.
 * A vigencia e decidida pela aplicacao (data de consulta como parametro), nunca pelo banco.
 */
public interface RestricaoRegulatoriaPort {

    record Restricao(UUID id, String paisCodigo, String paisNome, UUID productId, String produtoNome, String tipo,
            String severidade, String descricao, LocalDate inicio, LocalDate fim, String fonte, String fonteUrl,
            long version) {
    }

    record Nova(String paisCodigo, UUID productId, String tipo, String severidade, String descricao,
            LocalDate inicio, LocalDate fim, String fonte, String fonteUrl) {
    }

    /** Todas as restricoes do Tenant (qualquer vigencia). */
    List<Restricao> listar(UUID org);

    Optional<Restricao> porId(UUID org, UUID id);

    void inserir(UUID org, UUID id, Nova nova, UUID usuario);

    /** Define {@code data_fim}; {@code false} quando a restricao nao existe no Tenant. */
    boolean definirFim(UUID org, UUID id, LocalDate fim);

    /** Snapshot oficial da DU-E vinculada a exportacao, ja gravado localmente (sem consulta externa). */
    Optional<String> snapshotDue(UUID org, UUID exportId);

    /** Numero oficial da DU-E vinculada a exportacao (mais recente), se ja informado. */
    Optional<String> numeroOficialDue(UUID org, UUID exportId);
}
