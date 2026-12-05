package com.eip.modules.logistics.adapter.out.persistence;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * JPA entity mapping for the {@code embarque} table.
 */
@Entity
@Table(name = "embarque")
@Getter
@Setter
@NoArgsConstructor
public class EmbarqueEntity {

    @Id
    private UUID id;

    @Column(name = "organization_id", nullable = false)
    private UUID organizationId;

    @Column(name = "export_id")
    private UUID exportId;

    private String reference;

    private String status;

    @Column(name = "porto_origem_id")
    private UUID portoOrigemId;

    @Column(name = "porto_destino_id")
    private UUID portoDestinoId;

    @Column(name = "navio_id")
    private UUID navioId;

    @Column(name = "transportadora_id")
    private UUID transportadoraId;

    private LocalDate etd;

    private LocalDate eta;
    /** V63: primeiro ETA informado do embarque (gravado uma unica vez). */
    @Column(name = "eta_original")
    private LocalDate etaOriginal;

    private String modal;

    // --- V49: campos completos do embarque (todos anulaveis) ---

    @Column(name = "shipment_number")
    private String shipmentNumber;

    @Column(name = "exporter_id")
    private UUID exporterId;

    @Column(name = "importer_id")
    private UUID importerId;

    @Column(name = "commodity_id")
    private UUID commodityId;

    private String commodity;

    private BigDecimal quantity;

    private String unit;

    private String incoterm;

    @Column(name = "shipping_company")
    private String shippingCompany;

    @Column(name = "booking_number")
    private String bookingNumber;

    @Column(name = "bill_of_lading_id")
    private UUID billOfLadingId;

    @Column(name = "freight_type")
    private String freightType;

    @Column(name = "transshipment_port_id")
    private UUID transshipmentPortId;

    @Column(name = "route_description")
    private String routeDescription;

    private LocalDate ata;

    @Column(name = "tracking_url")
    private String trackingUrl;

    @Column(name = "delay_risk_score")
    private Integer delayRiskScore;

    @Column(name = "freight_cost")
    private BigDecimal freightCost;

    @Column(name = "insurance_cost")
    private BigDecimal insuranceCost;

    @Column(name = "port_charges")
    private BigDecimal portCharges;

    private String currency;

    @Column(name = "due_id")
    private UUID dueId;

    @Column(name = "re_id")
    private UUID reId;

    @Column(name = "invoice_id")
    private UUID invoiceId;

    @Column(name = "packing_list_id")
    private UUID packingListId;

    @Column(name = "certificate_id")
    private UUID certificateId;

    @Column(name = "created_by")
    private UUID createdBy;

    @Column(name = "updated_by")
    private UUID updatedBy;

    @Version
    private long version;

    @Column(name = "created_at")
    private OffsetDateTime createdAt;

    @Column(name = "updated_at")
    private OffsetDateTime updatedAt;

    @OneToMany(mappedBy = "embarque", cascade = CascadeType.ALL,
            orphanRemoval = true, fetch = FetchType.LAZY)
    private List<ContainerEntity> containers = new ArrayList<>();
}
