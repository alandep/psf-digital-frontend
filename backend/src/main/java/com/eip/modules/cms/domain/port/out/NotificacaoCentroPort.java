package com.eip.modules.cms.domain.port.out;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Leitura das notificacoes visiveis ao usuario (as dele e as enviadas a todo o Tenant) com leitura individual:
 * notificacao do usuario usa {@code app_notification.read}; notificacao do Tenant usa {@code app_notification_leitura}.
 */
public interface NotificacaoCentroPort {

    record Linha(UUID id, String tipo, String titulo, String mensagem, String prioridade, String categoria, String canal,
            String origem, String link, boolean lida, boolean doUsuario, Instant criadaEm) {
    }

    /** Ultimas {@code limite} notificacoes visiveis ao usuario, mais recentes primeiro. */
    List<Linha> listar(UUID org, UUID usuario, int limite);

    boolean marcar(UUID org, UUID usuario, UUID id, boolean lida);

    int marcarTodas(UUID org, UUID usuario);

    long naoLidas(UUID org, UUID usuario);
}
