package com.eip.modules.bi.domain.port.out;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Linhas do Relatorio de Exportacoes (uma por exportacao nao cancelada, com o embarque e a DU-E mais recentes). */
public interface RelatorioExportacoesPort {

    record Linha(UUID id, String referencia, UUID clienteId, String cliente, String paisCodigo, String pais, UUID produtoId,
            String produto, BigDecimal quantidade, String unidade, BigDecimal valor, BigDecimal custo, String moeda,
            String incoterm, String porto, LocalDate dataEmbarque, String statusExportacao, String statusEmbarque,
            boolean embarcada, String due, Instant criadaEm) {
    }

    record Opcao(String value, String nome) {
    }

    List<Linha> linhas(UUID org);

    List<Opcao> paises(UUID org);

    List<Opcao> produtos(UUID org);

    List<Opcao> clientes(UUID org);
}
