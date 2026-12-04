package com.eip.modules.logistics.adapter.in.bff.dto.porto;

import com.eip.modules.logistics.api.Indicador;

/**
 * KPIs of the ports screen (docs/portos-contract.md section 3).
 *
 * @param totalPortos ports matching the filters
 * @param portosOperacionais ports with operationalStatus OPERACIONAL
 * @param portosCongestionados ports with congestionLevel HIGH or CRITICAL
 * @param scoreLogisticoMedio mean of the ports' logisticsScore that have a value, Sem_Dados when none
 * @param embarquesAtivos distinct active shipments (not ENTREGUE/CANCELADO) whose origin,
 *        destination or transshipment port is one of the filtered ports
 */
public record PortoKpis(
        int totalPortos,
        int portosOperacionais,
        int portosCongestionados,
        Indicador<Integer> scoreLogisticoMedio,
        long embarquesAtivos) {
}
