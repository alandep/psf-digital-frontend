package com.eip.modules.logistics.adapter.in.bff.dto.embarque;

/**
 * List alert produced by the Motor_Indicadores. {@code tipo} is one of ETA_VENCIDA, ATRASO,
 * DOCUMENTOS_PENDENTES, CERTIFICADO_VENCIDO.
 */
public record EmbarqueAlertaDTO(String embarqueId, String shipmentNumber, String tipo, String mensagem) {
}
