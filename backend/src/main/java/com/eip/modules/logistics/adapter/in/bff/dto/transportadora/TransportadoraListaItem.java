package com.eip.modules.logistics.adapter.in.bff.dto.transportadora;

import com.eip.modules.logistics.api.Indicador;
import java.math.BigDecimal;

/**
 * One row of the carriers list (docs/transportadoras-contract.md section 4).
 *
 * @param cnpj 14 digits, no mask
 * @param modalPrincipal vocabulary of the contract (RODOVIÁRIO, FERROVIÁRIO, MARÍTIMO, FLUVIAL, AÉREO, MULTIMODAL)
 * @param status ATIVA, INATIVA, SUSPENSA or HOMOLOGAÇÃO
 * @param score carrier score 0..100, Sem_Dados without delivered shipments
 * @param sla percent of delivered shipments with ATA on or before ETA
 * @param custoPorTonelada freight cost per tonne in BRL
 * @param totalEntregas shipments with shipmentStatus ENTREGUE linked to the carrier
 */
public record TransportadoraListaItem(
        String id,
        String razaoSocial,
        String nomeFantasia,
        String cnpj,
        String modalPrincipal,
        String country,
        String state,
        String city,
        String status,
        Indicador<Integer> score,
        Indicador<BigDecimal> sla,
        Indicador<BigDecimal> custoPorTonelada,
        int totalEntregas) {
}
