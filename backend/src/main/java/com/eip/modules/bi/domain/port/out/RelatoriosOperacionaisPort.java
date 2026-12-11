package com.eip.modules.bi.domain.port.out;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Dados somente leitura dos relatorios Logistico e de Compliance. */
public interface RelatoriosOperacionaisPort {

    record Embarque(UUID id, String referencia, String navio, String portoOrigem, String portoDestino, String destinoPais,
            int containers, LocalDate etd, LocalDate eta, LocalDate etaOriginal, LocalDate ata, String status, String armador,
            BigDecimal custo, String moeda) {
    }

    /** Contagens para os requisitos de conformidade calculados. */
    record Conformidade(boolean credencialSiscomex, long exportacoesEmbarcadas, long embarcadasComDue, long exportacoesConfirmadas,
            long confirmadasComInvoice, long certificadosValidos, long certificadosVencidos, long certificadosVencendo,
            LocalDate proximoVencimentoCertificado, long clientesAtivos, long clientesComScreening, long recebimentosVencidos,
            BigDecimal valorVencido, long esgValidas, long esgVencidas, LocalDate ultimaExportacao) {
    }

    List<Embarque> embarques(UUID org);

    Conformidade conformidade(UUID org, LocalDate hoje);
}
