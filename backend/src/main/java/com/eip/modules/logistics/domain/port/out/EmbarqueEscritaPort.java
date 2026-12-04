package com.eip.modules.logistics.domain.port.out;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.eip.modules.logistics.domain.model.ShipmentStatus;

/**
 * Outbound port: escrita do embarque completo (abas Geral e Transporte) e verificacoes de
 * integridade que dependem do armazenamento. Toda operacao e restrita ao Tenant informado.
 */
public interface EmbarqueEscritaPort {

    /** Cadastros referenciados pelo embarque, validados contra o Tenant. */
    enum Cadastro { CLIENTE, PRODUTO, PORTO, NAVIO, TRANSPORTADORA, CONTRATO, BILL_OF_LADING }

    /** Container gravado junto do embarque. {@code tipo} e o codigo exato (ex.: 40HQ). */
    record ContainerDados(
            UUID id,
            String numero,
            String tipo,
            String sealNumber,
            BigDecimal tara,
            BigDecimal grossWeight,
            BigDecimal netWeight,
            LocalDate stuffingDate) {
    }

    /**
     * Campos graváveis do embarque. Em leitura {@code version} e a persistida; em atualizacao e a
     * versao esperada pelo chamador (divergente: conflito).
     */
    record EmbarqueDados(
            UUID id,
            String shipmentNumber,
            UUID contractId,
            UUID exporterId,
            UUID importerId,
            UUID commodityId,
            BigDecimal quantity,
            String unit,
            String incoterm,
            String transportMode,
            UUID vesselId,
            UUID shippingCompanyId,
            String bookingNumber,
            UUID billOfLadingId,
            String freightType,
            UUID portOriginId,
            UUID portDestinationId,
            UUID transshipmentPortId,
            String routeDescription,
            LocalDate etd,
            LocalDate eta,
            LocalDate ata,
            String trackingUrl,
            ShipmentStatus status,
            BigDecimal freightCost,
            BigDecimal insuranceCost,
            BigDecimal portCharges,
            String currency,
            List<ContainerDados> containers,
            long version) {
    }

    Optional<EmbarqueDados> buscar(UUID org, UUID id);

    /**
     * Insere o embarque (versao inicial 0) e vincula o BL por {@code embarque_id}.
     *
     * @throws com.eip.platform.error.ConcurrentModificationConflictException nunca na criacao
     */
    EmbarqueDados criar(UUID org, UUID userId, EmbarqueDados dados);

    /**
     * Atualiza o embarque; {@code dados.version()} e a versao esperada.
     *
     * @throws com.eip.platform.error.ConcurrentModificationConflictException versao divergente
     */
    EmbarqueDados atualizar(UUID org, UUID userId, EmbarqueDados dados);

    /** Existe outro embarque do Tenant (diferente de {@code excetoId}) com esse numero. */
    boolean numeroExiste(UUID org, String shipmentNumber, UUID excetoId);

    /** Maior sequencial NNNNN dos numeros {@code prefixo + NNNNN} do Tenant; 0 se nao ha. */
    int maiorSequencial(UUID org, String prefixo);

    boolean existe(UUID org, Cadastro cadastro, UUID id);

    /** DU-E, RE, Invoice, Packing List, Certificado ou BL ligados ao embarque. */
    boolean temDocumentosVinculados(UUID org, UUID id);

    void excluir(UUID org, UUID id);
}
