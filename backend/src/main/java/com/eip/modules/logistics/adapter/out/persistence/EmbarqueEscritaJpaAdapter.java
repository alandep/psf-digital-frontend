package com.eip.modules.logistics.adapter.out.persistence;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.EntityManager;
import jakarta.persistence.OptimisticLockException;
import jakarta.persistence.PersistenceException;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Component;

import com.eip.modules.logistics.domain.model.LogisticsException;
import com.eip.modules.logistics.domain.model.LogisticsException.FieldIssue;
import com.eip.modules.logistics.domain.model.ShipmentStatus;
import com.eip.modules.logistics.domain.port.out.EmbarqueEscritaPort;
import com.eip.platform.error.ConcurrentModificationConflictException;
import com.eip.platform.error.ResourceNotFoundException;

/**
 * Adapter JPA/JDBC da escrita do embarque completo. Executa na transacao do chamador (RLS FORCE
 * ja aplicado) e filtra {@code organization_id} explicitamente. Nomes de tabela vem de uma
 * lista fechada; valores sempre como parametros.
 */
@Component
class EmbarqueEscritaJpaAdapter implements EmbarqueEscritaPort {

    private static final String MSG_NUMERO_DUPLICADO = "N\u00famero de embarque j\u00e1 cadastrado";

    private static final Map<Cadastro, String> TABELAS = Map.of(
            Cadastro.CLIENTE, "customer",
            Cadastro.PRODUTO, "product",
            Cadastro.PORTO, "porto",
            Cadastro.NAVIO, "navio",
            Cadastro.TRANSPORTADORA, "transportadora",
            Cadastro.CONTRATO, "export",
            Cadastro.BILL_OF_LADING, "bill_of_lading");

    private final EmbarqueJpaRepository jpa;
    private final JdbcTemplate jdbc;
    private final EntityManager em;

    EmbarqueEscritaJpaAdapter(EmbarqueJpaRepository jpa, JdbcTemplate jdbc, EntityManager em) {
        this.jpa = jpa;
        this.jdbc = jdbc;
        this.em = em;
    }

    @Override
    public Optional<EmbarqueDados> buscar(UUID org, UUID id) {
        return jpa.findByIdAndOrganizationId(id, org).map(EmbarqueEscritaJpaAdapter::toDados);
    }

    @Override
    public EmbarqueDados criar(UUID org, UUID userId, EmbarqueDados dados) {
        EmbarqueEntity entity = new EmbarqueEntity();
        entity.setId(dados.id());
        entity.setOrganizationId(org);
        entity.setVersion(0L);
        entity.setCreatedAt(OffsetDateTime.now());
        entity.setCreatedBy(userId);
        return gravar(org, userId, entity, dados, true);
    }

    @Override
    public EmbarqueDados atualizar(UUID org, UUID userId, EmbarqueDados dados) {
        EmbarqueEntity entity = jpa.findByIdAndOrganizationId(dados.id(), org)
                .orElseThrow(() -> new ResourceNotFoundException("Embarque nao encontrado: " + dados.id()));
        if (entity.getVersion() != dados.version()) {
            throw new ConcurrentModificationConflictException(
                    "Embarque modificado concorrentemente: " + dados.id());
        }
        return gravar(org, userId, entity, dados, false);
    }

    private EmbarqueDados gravar(UUID org, UUID userId, EmbarqueEntity e, EmbarqueDados d, boolean novo) {
        e.setUpdatedBy(userId);
        e.setUpdatedAt(OffsetDateTime.now());
        e.setShipmentNumber(d.shipmentNumber());
        e.setReference(d.shipmentNumber());
        e.setExportId(d.contractId());
        e.setExporterId(d.exporterId());
        e.setImporterId(d.importerId());
        e.setCommodityId(d.commodityId());
        e.setQuantity(d.quantity());
        e.setUnit(d.unit());
        e.setIncoterm(d.incoterm());
        e.setModal(d.transportMode());
        e.setNavioId(d.vesselId());
        e.setTransportadoraId(d.shippingCompanyId());
        e.setBookingNumber(d.bookingNumber());
        e.setBillOfLadingId(d.billOfLadingId());
        e.setFreightType(d.freightType());
        e.setPortoOrigemId(d.portOriginId());
        e.setPortoDestinoId(d.portDestinationId());
        e.setTransshipmentPortId(d.transshipmentPortId());
        e.setRouteDescription(d.routeDescription());
        e.setEtd(d.etd());
        e.setEta(d.eta());
        if (e.getEtaOriginal() == null && d.eta() != null) {
            // V63: o ETA original e o primeiro ETA informado e nunca mais muda.
            e.setEtaOriginal(d.eta());
        }
        e.setAta(d.ata());
        e.setTrackingUrl(d.trackingUrl());
        e.setStatus(d.status().name());
        e.setFreightCost(d.freightCost());
        e.setInsuranceCost(d.insuranceCost());
        e.setPortCharges(d.portCharges());
        e.setCurrency(d.currency());
        syncContainers(org, e, d.containers());
        try {
            if (novo) {
                // persist (nao merge): id atribuido + @Version faria o merge tratar a linha como obsoleta.
                em.persist(e);
            }
            em.flush();
        } catch (ObjectOptimisticLockingFailureException | OptimisticLockException ex) {
            throw new ConcurrentModificationConflictException(
                    "Embarque modificado concorrentemente: " + d.id(), ex);
        } catch (DataIntegrityViolationException | PersistenceException ex) {
            if (causaContem(ex, "ux_embarque_org_shipment_number")) {
                throw new LogisticsException("DUPLICATE_SHIPMENT_NUMBER", MSG_NUMERO_DUPLICADO, 409,
                        List.of(new FieldIssue("shipmentNumber", MSG_NUMERO_DUPLICADO)));
            }
            throw ex;
        }
        vincularBillOfLading(org, e.getId(), e.getBillOfLadingId());
        return toDados(e);
    }

    private static boolean causaContem(Throwable ex, String texto) {
        for (Throwable t = ex; t != null; t = t.getCause()) {
            if (t.getMessage() != null && t.getMessage().contains(texto)) {
                return true;
            }
            if (t.getCause() == t) {
                break;
            }
        }
        return false;
    }

    /** Atualiza por id os containers existentes, insere os novos e remove os ausentes. */
    private static void syncContainers(UUID org, EmbarqueEntity e, List<ContainerDados> novos) {
        List<ContainerDados> alvo = novos == null ? List.of() : novos;
        Map<UUID, ContainerEntity> atuais = new HashMap<>();
        Map<String, ContainerEntity> porNumero = new HashMap<>();
        for (ContainerEntity c : e.getContainers()) {
            atuais.put(c.getId(), c);
            if (c.getNumero() != null) {
                porNumero.put(c.getNumero(), c);
            }
        }
        List<ContainerEntity> resultado = new ArrayList<>();
        for (ContainerDados c : alvo) {
            // Sem id, reaproveita a linha de mesmo numero (evita violar uq_container_embarque_numero,
            // pois o Hibernate insere antes de remover orfaos no flush).
            ContainerEntity ce = c.id() != null ? atuais.get(c.id()) : porNumero.get(c.numero());
            if (ce != null && resultado.contains(ce)) {
                ce = null;
            }
            if (ce == null) {
                ce = new ContainerEntity();
                ce.setId(c.id() != null ? c.id() : UUID.randomUUID());
                ce.setEmbarque(e);
                ce.setOrganizationId(org);
            }
            ce.setNumero(c.numero());
            if (ce.getTamanho() == null || !java.util.Objects.equals(ce.getTipo(), c.tipo())) {
                // Mantem a tela Containers coerente com a aba do embarque (mapa legado -> tela, ponto A2).
                var equip = com.eip.modules.logistics.domain.model.ContainerType.fromCode(c.tipo())
                        .flatMap(com.eip.modules.logistics.domain.model.ContainerVocabularioMapa::paraTela);
                if (equip.isPresent()) {
                    ce.setTamanho(equip.get().tamanho().code());
                    ce.setTipoEquipamento(equip.get().tipo().name());
                }
            }
            ce.setTipo(c.tipo());
            ce.setSealNumber(c.sealNumber());
            ce.setTara(c.tara());
            ce.setGrossWeight(c.grossWeight());
            ce.setNetWeight(c.netWeight());
            ce.setStuffingDate(c.stuffingDate());
            resultado.add(ce);
        }
        e.getContainers().clear();
        e.getContainers().addAll(resultado);
    }

    /** O BL aponta para o embarque por {@code bill_of_lading.embarque_id} (um BL por embarque). */
    private void vincularBillOfLading(UUID org, UUID embarqueId, UUID blId) {
        if (blId == null) {
            jdbc.update("UPDATE bill_of_lading SET embarque_id = NULL WHERE organization_id = ? AND embarque_id = ?",
                    org, embarqueId);
            return;
        }
        jdbc.update("UPDATE bill_of_lading SET embarque_id = NULL WHERE organization_id = ?"
                + " AND embarque_id = ? AND id <> ?", org, embarqueId, blId);
        jdbc.update("UPDATE embarque SET bill_of_lading_id = NULL WHERE organization_id = ?"
                + " AND bill_of_lading_id = ? AND id <> ?", org, blId, embarqueId);
        jdbc.update("UPDATE bill_of_lading SET embarque_id = ? WHERE organization_id = ? AND id = ?",
                embarqueId, org, blId);
    }

    @Override
    public boolean numeroExiste(UUID org, String shipmentNumber, UUID excetoId) {
        Boolean existe = jdbc.queryForObject("SELECT EXISTS (SELECT 1 FROM embarque WHERE organization_id = ?"
                + " AND shipment_number = ? AND (?::uuid IS NULL OR id <> ?::uuid))",
                Boolean.class, org, shipmentNumber, excetoId, excetoId);
        return Boolean.TRUE.equals(existe);
    }

    @Override
    public int maiorSequencial(UUID org, String prefixo) {
        Integer maior = jdbc.queryForObject("SELECT COALESCE(MAX(CAST(substring(shipment_number FROM ?) AS integer)), 0)"
                + " FROM embarque WHERE organization_id = ? AND shipment_number ~ ('^' || ? || '[0-9]{5}$')",
                Integer.class, prefixo.length() + 1, org, prefixo);
        return maior == null ? 0 : maior;
    }

    @Override
    public boolean existe(UUID org, Cadastro cadastro, UUID id) {
        String tabela = TABELAS.get(cadastro);
        Boolean existe = jdbc.queryForObject("SELECT EXISTS (SELECT 1 FROM " + tabela
                + " WHERE organization_id = ? AND id = ?)", Boolean.class, org, id);
        return Boolean.TRUE.equals(existe);
    }

    @Override
    public boolean temDocumentosVinculados(UUID org, UUID id) {
        Boolean vinculado = jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM embarque WHERE organization_id = ? AND id = ?"
                + "   AND (due_id IS NOT NULL OR re_id IS NOT NULL OR invoice_id IS NOT NULL"
                + "        OR packing_list_id IS NOT NULL OR certificate_id IS NOT NULL"
                + "        OR bill_of_lading_id IS NOT NULL))"
                + " OR EXISTS (SELECT 1 FROM bill_of_lading WHERE organization_id = ? AND embarque_id = ?)"
                + " OR EXISTS (SELECT 1 FROM packing_list WHERE organization_id = ? AND embarque_id = ?)",
                Boolean.class, org, id, org, id, org, id);
        return Boolean.TRUE.equals(vinculado);
    }

    @Override
    public void excluir(UUID org, UUID id) {
        jpa.findByIdAndOrganizationId(id, org).ifPresent(e -> {
            jpa.delete(e);
            jpa.flush();
        });
    }

    private static EmbarqueDados toDados(EmbarqueEntity e) {
        List<ContainerDados> containers = new ArrayList<>();
        for (ContainerEntity c : e.getContainers()) {
            containers.add(new ContainerDados(c.getId(), c.getNumero(), c.getTipo(), c.getSealNumber(),
                    c.getTara(), c.getGrossWeight(), c.getNetWeight(), c.getStuffingDate()));
        }
        return new EmbarqueDados(e.getId(), e.getShipmentNumber(), e.getExportId(), e.getExporterId(),
                e.getImporterId(), e.getCommodityId(), e.getQuantity(), e.getUnit(), e.getIncoterm(),
                e.getModal(), e.getNavioId(), e.getTransportadoraId(), e.getBookingNumber(),
                e.getBillOfLadingId(), e.getFreightType(), e.getPortoOrigemId(), e.getPortoDestinoId(),
                e.getTransshipmentPortId(), e.getRouteDescription(), e.getEtd(), e.getEta(), e.getAta(),
                e.getTrackingUrl(), ShipmentStatus.valueOf(e.getStatus()), e.getFreightCost(),
                e.getInsuranceCost(), e.getPortCharges(), e.getCurrency(), containers, e.getVersion());
    }
}
