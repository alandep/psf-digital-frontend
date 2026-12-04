package com.eip.modules.logistics.domain.port.out;

import java.util.List;

/** Outbound port: renders the shipment list report as PDF. */
public interface EmbarquePdfPort {

    /** One report row, already formatted for display (pt-BR). */
    record Linha(
            String numero,
            String status,
            String tracking,
            String exportador,
            String commodity,
            String quantidade,
            String origem,
            String destino,
            String etd,
            String eta,
            String diasAtraso) {
    }

    byte[] relatorio(String tenant, String geradoEm, String filtros, int total, List<Linha> linhas);
}
