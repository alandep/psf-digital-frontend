package com.eip.modules.logistics.domain.port.out;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Outbound port: cache da consulta regulatoria ({@code embarque_regulatory_status}, V55), uma linha
 * por embarque e tipo (DUE/LPCO/PTAX). Escopo do Tenant; o payload e um JSON sem segredos.
 */
public interface EmbarqueStatusOficialCachePort {

    /** Linha de cache. */
    record Entrada(String payload, String source, Instant queriedAt) {
    }

    Optional<Entrada> buscar(UUID org, UUID embarqueId, String kind);

    /** Insere ou substitui a linha do embarque/tipo. */
    void gravar(UUID org, UUID embarqueId, String kind, Entrada entrada);
}
