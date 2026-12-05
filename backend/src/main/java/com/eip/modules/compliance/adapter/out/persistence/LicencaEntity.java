package com.eip.modules.compliance.adapter.out.persistence;

import java.time.LocalDate;
import java.time.OffsetDateTime;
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
 * JPA entity mapping for the {@code licenca} table (V11).
 */
@Entity
@Table(name = "licenca")
@Getter
@Setter
@NoArgsConstructor
public class LicencaEntity {

    @Id
    private UUID id;

    @Column(name = "organization_id", nullable = false)
    private UUID organizationId;

    @Column(name = "name", nullable = false)
    private String name;

    private String tipo;

    private String orgao;

    private String numero;

    @Column(nullable = false)
    private String status;

    @Column(name = "emitida_em")
    private LocalDate emitidaEm;

    @Column(name = "valida_ate")
    private LocalDate validaAte;

    @Version
    private long version;

    @Column(name = "created_at")
    private OffsetDateTime createdAt;

    // ---- V68: campos da tela Compliance & Licencas (todos anulaveis; preservados pelo mapper atual) ----
    @Column(name = "numero_oficial")
    private String numeroOficial;
    @Column(name = "empresa_id")
    private UUID empresaId;
    @Column(name = "product_id")
    private UUID productId;
    @Column(name = "codigo_produto")
    private String codigoProduto;
    @Column(name = "pais_destino")
    private String paisDestino;
    @Column(name = "orgao_regulador_id")
    private UUID orgaoReguladorId;
    @Column(name = "orgao_legado")
    private String orgaoLegado;
    @Column(name = "responsavel_id")
    private UUID responsavelId;
    @Column(name = "export_id")
    private UUID exportId;
    @Column(name = "contrato_id")
    private UUID contratoId;
    private String observacoes;
    @Column(name = "score_compliance")
    private Integer scoreCompliance;
    @Column(name = "score_calculado_em")
    private OffsetDateTime scoreCalculadoEm;
    private String risco;
    @Column(name = "status_oficial")
    private String statusOficial;
    @Column(name = "status_oficial_fonte")
    private String statusOficialFonte;
    @Column(name = "status_oficial_ambiente")
    private String statusOficialAmbiente;
    @Column(name = "status_oficial_consultado_em")
    private OffsetDateTime statusOficialConsultadoEm;
    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt = OffsetDateTime.now();
    @Column(name = "created_by")
    private UUID createdBy;
    @Column(name = "updated_by")
    private UUID updatedBy;
}
