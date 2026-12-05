package com.eip.modules.compliance.domain.port.out;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Outbound port da Timeline_Licenca: somente inclusao e leitura paginada (append-only, V74). Nao existe
 * atualizacao nem exclusao.
 */
public interface TimelineLicencaRepositoryPort {

    /** Origem padrao dos eventos gerados pelo EIP; eventos de orgaos usam o nome do orgao. */
    String ORIGEM_EIP = "EIP";

    /** Tamanho fixo da pagina da aba Timeline. */
    int TAMANHO_PAGINA = 50;

    /** Evento persistido; {@code detalhesJson} e o JSON bruto da coluna {@code detalhes}. */
    record Evento(UUID id, UUID licencaId, String evento, Instant ocorridoEm, UUID usuarioId, String origem,
            String detalhesJson) {
    }

    /**
     * Acrescenta um evento na transacao do chamador e publica o evento de auditoria correspondente
     * ({@code audit_event}).
     *
     * @param usuarioId autor (nulo para eventos do sistema)
     * @param origem    "EIP" ou o nome do orgao regulador
     * @param detalhes  dados estruturados do evento (podem ser vazios)
     */
    Evento registrar(UUID organizationId, UUID licencaId, UUID usuarioId, String evento, String origem,
            Map<String, Object> detalhes);

    /** Eventos da licenca em ordem decrescente de ocorrencia; {@code pagina} comeca em 0. */
    List<Evento> listar(UUID organizationId, UUID licencaId, int pagina, int tamanho);

    long contar(UUID organizationId, UUID licencaId);
}