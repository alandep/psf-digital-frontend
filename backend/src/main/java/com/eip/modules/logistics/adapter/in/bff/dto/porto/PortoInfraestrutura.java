package com.eip.modules.logistics.adapter.in.bff.dto.porto;

import java.math.BigDecimal;
import java.util.List;

/** "Infraestrutura" tab and infrastructure block of the registration; read from the port registry only. */
public record PortoInfraestrutura(
        Integer berthCount,
        BigDecimal maxDraft,
        Long storageCapacity,
        Integer siloCount,
        Integer warehouseCount,
        Integer containerYardCapacity,
        List<String> equipment,
        Integer dailyMovementCapacity,
        List<String> supportedModals,
        List<String> customsServices) {
}
