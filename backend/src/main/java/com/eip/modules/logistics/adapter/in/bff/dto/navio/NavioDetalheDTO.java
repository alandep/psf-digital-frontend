package com.eip.modules.logistics.adapter.in.bff.dto.navio;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;

import com.eip.modules.logistics.domain.model.NavioStatus;
import com.eip.modules.logistics.domain.model.NavioTipo;
import com.eip.modules.logistics.domain.model.UnidadeCapacidade;

/**
 * Detalhe do navio: os campos de {@link NavioResumoDTO} mais as abas Especificações e Viagem Atual.
 * {@code semDados} mapeia campo para o motivo do Sem_Dados (por exemplo, "speed" para "Sem fonte AIS").
 */
public record NavioDetalheDTO(
        String id,
        String name,
        String imoNumber,
        String flagCode,
        String flagName,
        NavioTipo vesselType,
        BigDecimal capacity,
        UnidadeCapacidade capacityUnit,
        String operatorId,
        String operatorName,
        String location,
        LocalDate eta,
        NavioStatus status,
        boolean delayed,
        int delayDays,
        int linkedShipmentsCount,
        long version,
        NavioEspecificacoesDTO especificacoes,
        NavioViagemAtualDTO viagemAtual,
        Map<String, String> semDados,
        NavioIaDTO ia) {
}