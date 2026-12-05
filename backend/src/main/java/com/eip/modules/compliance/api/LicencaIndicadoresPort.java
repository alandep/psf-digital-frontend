package com.eip.modules.compliance.api;

import java.math.BigDecimal;

/**
 * Public API of the compliance module: indicadores de licencas calculados pelo Motor_Compliance (Formula F7) para
 * o dashboard principal. O Tenant vem do contexto da requisicao.
 *
 * @param scoreComplianceMedio media (1 casa, HALF_UP) ou {@code null} em Sem_Dados
 */
public interface LicencaIndicadoresPort {

    record Indicadores(long total, long ativas, long vencidas, long vencendo30Dias, long naoConformidades,
            BigDecimal scoreComplianceMedio) {
    }

    Indicadores indicadores();
}
