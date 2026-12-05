package com.eip.modules.compliance.api;

import java.util.List;
import java.util.UUID;

/**
 * Public API of the compliance module: exportacoes bloqueadas pela regra unica do Motor_Compliance
 * ({@code classificarBloqueio}, Formula F12). Consumida pelo dashboard principal e pela Tela_Embarques. Nao
 * altera nem substitui {@link ComplianceAlertCountPort} (contagem de {@code screening}). O Tenant vem do contexto
 * da requisicao.
 */
public interface ExportacaoBloqueadaPort {

    /** Motivo do bloqueio, apontando o registro de origem. */
    record Motivo(String regra, String descricao, String sourceKind, String sourceId) {
    }

    record ExportacaoBloqueada(UUID exportId, String referencia, List<Motivo> motivos) {
    }

    /** KPI Exportacoes Bloqueadas: zero quando nao ha exportacao nao concluida. */
    long contarBloqueadas();

    /** Exportacoes nao concluidas bloqueadas, com os motivos. */
    List<ExportacaoBloqueada> listarBloqueadas();

    /** Se a exportacao esta bloqueada; falso para exportacao de outro Tenant ou inexistente. */
    boolean estaBloqueada(UUID exportId);
}
