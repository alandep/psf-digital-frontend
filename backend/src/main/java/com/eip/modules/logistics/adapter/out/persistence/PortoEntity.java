package com.eip.modules.logistics.adapter.out.persistence;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * JPA entity mapping for the {@code porto} registry table.
 */
@Entity
@Table(name = "porto")
@Getter
@Setter
@NoArgsConstructor
public class PortoEntity {

    @Id
    private UUID id;

    @Column(name = "organization_id", nullable = false)
    private UUID organizationId;

    private String code;

    private String name;

    private String country;

    /** FK para porto_referencia.codigo (V43); referencia, nunca copia. */
    @Column(name = "porto_referencia_id")
    private String portoReferenciaId;

    private String unlocode;

    private String city;

    private BigDecimal latitude;

    private BigDecimal longitude;

    private String type;

    private String operator;

    @Column(name = "annual_capacity")
    private Long annualCapacity;

    @Column(name = "operational_status")
    private String operationalStatus;

    @Column(name = "operating_hours")
    private String operatingHours;

    @Column(name = "berths_count")
    private Integer berthsCount;

    @Column(name = "max_draft")
    private BigDecimal maxDraft;

    @Column(name = "storage_capacity")
    private Long storageCapacity;

    @Column(name = "silos_count")
    private Integer silosCount;

    @Column(name = "warehouses_count")
    private Integer warehousesCount;

    @Column(name = "container_yard_capacity")
    private Integer containerYardCapacity;

    /** JSON serializado (jsonb). */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "equipment")
    private String equipment;

    @Column(name = "daily_throughput")
    private Integer dailyThroughput;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "modals_served", columnDefinition = "text[]")
    private String[] modalsServed;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "customs_services", columnDefinition = "text[]")
    private String[] customsServices;

    @Column(name = "created_by")
    private UUID createdBy;

    @Column(name = "updated_by")
    private UUID updatedBy;

    @Column(name = "updated_at")
    private Instant updatedAt;

    /** Optimistic-lock version (V57); null while the entity is new. */
    @Version
    private Long version;
}
