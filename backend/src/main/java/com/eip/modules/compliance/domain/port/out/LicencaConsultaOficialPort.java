package com.eip.modules.compliance.domain.port.out;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Outbound port do cache da consulta oficial somente leitura de uma licenca ({@code licenca_consulta_oficial}, V75).
 * O TTL de 5 minutos e aplicado pela aplicacao, nao pelo banco.
 */
public interface LicencaConsultaOficialPort {

    /** Resultado guardado: payload JSON reduzido ({@code chave}, {@code status}, {@code ambiente}). */
    record Consulta(String payload, String fonte, String ambiente, Instant queriedAt) {
    }

    Optional<Consulta> buscar(UUID org, UUID licencaId);

    /** Grava (ou substitui) a ultima consulta bem-sucedida da licenca. */
    void gravar(UUID org, UUID licencaId, Consulta consulta);
}
