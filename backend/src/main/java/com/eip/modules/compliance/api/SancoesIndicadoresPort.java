package com.eip.modules.compliance.api;

import java.time.OffsetDateTime;

/**
 * Public API of the compliance module: indicadores de sancoes calculados pelo Motor_Correspondencia para o modulo
 * bi, o Motor_Compliance e o dashboard principal. O Tenant vem do contexto da requisicao.
 *
 * @param entidadesMonitoradas        entidades distintas verificadas
 * @param matchesEncontrados          verificacoes com status MATCH_POTENCIAL ou MATCH_CONFIRMADO
 * @param entidadesMatchConfirmado    entidades distintas com ao menos uma verificacao MATCH_CONFIRMADO
 * @param listasAtivas                listas de sancoes ativas
 * @param ultimaVerificacao           data da verificacao mais recente ou {@code null} em Sem_Dados
 */
public interface SancoesIndicadoresPort {

    record Indicadores(long entidadesMonitoradas, long matchesEncontrados, long entidadesMatchConfirmado,
            long listasAtivas, OffsetDateTime ultimaVerificacao) {
    }

    Indicadores indicadores();
}
