package com.eip.modules.logistics.adapter.out.persistence;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * JPA entity mapping for the {@code transportadora} registry table.
 */
@Entity
@Table(name = "transportadora")
@Getter
@Setter
@NoArgsConstructor
public class TransportadoraEntity {

    @Id
    private UUID id;

    @Column(name = "organization_id", nullable = false)
    private UUID organizationId;

    private String name;

    private String tipo;

    private String contato;

    @Column(name = "legal_name")
    private String legalName;

    @Column(name = "trade_name")
    private String tradeName;

    /** Only digits (14). */
    private String cnpj;

    @Column(name = "primary_modal")
    private String primaryModal;

    private String country;

    private String state;

    private String city;

    private String address;

    @Column(name = "contact_name")
    private String contactName;

    private String phone;

    private String email;

    private String website;

    private String status;

    @Column(name = "created_by")
    private UUID createdBy;

    @Column(name = "updated_by")
    private UUID updatedBy;

    @Column(name = "created_at", insertable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at")
    private Instant updatedAt;

    @Version
    private Long version;
}
