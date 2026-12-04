package com.eip.modules.logistics.domain.port.out;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Outbound port: write side of the port registry (docs/portos-contract.md, section 3). Executes in the
 * caller's transaction (RLS already applied).
 */
public interface PortoCadastroPort {

    /** Row of the global porto_referencia table. */
    record Referencia(String codigo, String nome, String pais) {
    }

    /** Values to persist; name, UN/LOCODE and country come from {@link #ref}. */
    record Gravar(
            UUID id,
            UUID organizationId,
            UUID userId,
            Referencia ref,
            String city,
            BigDecimal latitude,
            BigDecimal longitude,
            String portType,
            String operator,
            Long annualCapacity,
            String operationalStatus,
            String operatingHours,
            Integer berthCount,
            BigDecimal maxDraft,
            Long storageCapacity,
            Integer siloCount,
            Integer warehouseCount,
            Integer containerYardCapacity,
            List<String> equipment,
            Integer dailyThroughput,
            List<String> supportedModals,
            List<String> customsServices) {
    }

    Optional<Referencia> referencia(String codigo);

    /** True when another port of the Tenant (not {@code excluirId}) already has the UN/LOCODE. */
    boolean existeUnlocode(UUID org, String unlocode, UUID excluirId);

    /** Inserts; a unique-index violation is reported as 409 "Porto já cadastrado". */
    void criar(Gravar dados);

    /** Updates the row; throws 404 if missing and 409 if {@code versaoEsperada} differs from the stored one. */
    void atualizar(Gravar dados, long versaoEsperada);
}
