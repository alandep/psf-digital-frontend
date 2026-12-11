package com.eip.modules.commandcenter.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Leitura consolidada de exportacoes, embarques, documentos e recebimentos do Tenant para o Command Center. */
public interface CommandCenterPort {

    /** Exportacao confirmada com o embarque mais recente (campos de embarque nulos se ainda nao ha embarque). */
    record Operacao(UUID exportId, String referencia, String clienteNome, String produtoNome, String origemPorto,
            String origemPais, String destinoPorto, String destinoPais, String statusEmbarque, LocalDate etd, LocalDate eta,
            LocalDate etaOriginal, LocalDate ata, Integer riscoAtraso, BigDecimal valor, String moeda, boolean temInvoice,
            boolean temPackingList, boolean temBl, boolean temCertificado, LocalDate invoiceEmitida,
            LocalDate packingEmitido, Instant criadaEm, Instant embarcadaEm, long recebimentos, long recebimentosPagos,
            Instant ultimoRecebimento) {
    }

    /** Embarque entregue (para OTIF e ciclo medio). */
    record Entrega(UUID exportId, LocalDate eta, LocalDate etaOriginal, LocalDate ata, Instant exportCriadaEm) {
    }

    /** Exportacoes confirmadas cujo ultimo embarque nao foi entregue nem cancelado. */
    List<Operacao> ativas(UUID org);

    List<Operacao> porId(UUID org, UUID exportId);

    List<Entrega> entregas(UUID org, LocalDate desde);
}
