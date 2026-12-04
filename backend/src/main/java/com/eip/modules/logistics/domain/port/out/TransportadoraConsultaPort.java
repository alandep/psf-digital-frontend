package com.eip.modules.logistics.domain.port.out;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.eip.modules.logistics.domain.model.ShipmentStatus;

/**
 * Outbound port: read-only queries of the carriers screen (registry rows and the delivered
 * shipments of each carrier). Every method is scoped to the tenant.
 */
public interface TransportadoraConsultaPort {

    /** Carrier registry row; {@code razaoSocial} falls back to the legacy {@code name} column. */
    record TransportadoraLinha(
            UUID id,
            String razaoSocial,
            String nomeFantasia,
            String cnpj,
            String modalPrincipal,
            String country,
            String state,
            String city,
            String status) {
    }

    /** Delivered shipment (ENTREGUE) linked to a carrier. */
    record EntregaLinha(
            UUID id,
            UUID transportadoraId,
            LocalDate eta,
            LocalDate ata,
            BigDecimal quantity,
            String unit,
            BigDecimal freightCost,
            String currency) {
    }

    /** Full registration row of one carrier (detail). {@code version} is 0 while the column does not exist. */
    record CadastroLinha(
            UUID id,
            String razaoSocial,
            String nomeFantasia,
            String cnpj,
            String modalPrincipal,
            String country,
            String state,
            String city,
            String address,
            String contactName,
            String phone,
            String email,
            String website,
            String status,
            Instant createdAt,
            Instant updatedAt,
            long version) {
    }

    /**
     * Shipment of the Tenant linked to a carrier (any status), with the port names and countries,
     * the inputs of the tracking calculation and the freight.
     */
    record EmbarqueLigadoLinha(
            UUID id,
            String shipmentNumber,
            String portoOrigemNome,
            String paisOrigem,
            UUID portoDestinoId,
            String portoDestinoNome,
            String paisDestino,
            String portoTransbordoNome,
            String paisTransbordo,
            String modal,
            BigDecimal quantity,
            String unit,
            LocalDate etd,
            LocalDate eta,
            LocalDate ata,
            ShipmentStatus status,
            int documentosPresentes,
            LocalDate certificadoValidade,
            BigDecimal freightCost,
            String currency,
            Instant updatedAt) {
    }

    List<TransportadoraLinha> transportadoras(UUID org);

    List<EntregaLinha> entregas(UUID org);

    /** Registration of the carrier, empty when it does not exist in the Tenant. */
    Optional<CadastroLinha> cadastro(UUID org, UUID id);

    /** All shipments linked to the carrier, {@code updatedAt} desc then id desc. */
    List<EmbarqueLigadoLinha> embarquesLigados(UUID org, UUID transportadoraId);
}
