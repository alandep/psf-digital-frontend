package com.eip.modules.logistics.adapter.in.bff.dto.porto;

/** Linked document of a shipment; same values Tela_Embarques shows. {@code kind}: DUE, RE, INVOICE, PACKING_LIST, BL, CERTIFICADO. */
public record PortoDocumento(String kind, String number, String status) {
}
