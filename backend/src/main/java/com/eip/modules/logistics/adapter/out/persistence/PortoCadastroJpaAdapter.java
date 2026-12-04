package com.eip.modules.logistics.adapter.out.persistence;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Component;

import com.eip.modules.logistics.domain.model.LogisticsException;
import com.eip.modules.logistics.domain.port.out.PortoCadastroPort;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Adapter JPA/JDBC da escrita do cadastro de portos. Executa na transacao do chamador (RLS FORCE
 * aplicado); {@code organization_id} tambem e filtrado explicitamente.
 */
@Component
class PortoCadastroJpaAdapter implements PortoCadastroPort {

    private static final ObjectMapper JSON = new ObjectMapper();

    private final PortoJpaRepository jpa;
    private final JdbcTemplate jdbc;

    PortoCadastroJpaAdapter(PortoJpaRepository jpa, JdbcTemplate jdbc) {
        this.jpa = jpa;
        this.jdbc = jdbc;
    }

    @Override
    public Optional<Referencia> referencia(String codigo) {
        return jdbc.query("SELECT codigo, nome, trim(pais) AS pais FROM porto_referencia WHERE codigo = ?",
                (rs, i) -> new Referencia(rs.getString("codigo"), rs.getString("nome"), rs.getString("pais")),
                codigo).stream().findFirst();
    }

    @Override
    public boolean existeUnlocode(UUID org, String unlocode, UUID excluirId) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM porto WHERE organization_id = ?"
                + " AND unlocode = ? AND id <> ?", Integer.class, org, unlocode, excluirId);
        return n != null && n > 0;
    }

    @Override
    public void criar(Gravar d) {
        PortoEntity e = new PortoEntity();
        e.setId(d.id());
        e.setOrganizationId(d.organizationId());
        e.setCreatedBy(d.userId());
        aplicar(e, d);
        salvar(e);
    }

    @Override
    public void atualizar(Gravar d, long versaoEsperada) {
        PortoEntity e = jpa.findById(d.id())
                .filter(p -> d.organizationId().equals(p.getOrganizationId()))
                .orElseThrow(() -> LogisticsException.notFound("NOT_FOUND", "Porto não encontrado"));
        if (e.getVersion() == null || e.getVersion() != versaoEsperada) {
            throw LogisticsException.conflict("VERSION_CONFLICT",
                    "O porto foi alterado por outro usuário. Recarregue e tente novamente.");
        }
        aplicar(e, d);
        salvar(e);
    }

    private void salvar(PortoEntity e) {
        try {
            jpa.saveAndFlush(e);
        } catch (DataIntegrityViolationException ex) {
            throw LogisticsException.conflict("CONFLICT", "Porto já cadastrado");
        } catch (ObjectOptimisticLockingFailureException ex) {
            throw LogisticsException.conflict("VERSION_CONFLICT",
                    "O porto foi alterado por outro usuário. Recarregue e tente novamente.");
        }
    }

    private static void aplicar(PortoEntity e, Gravar d) {
        e.setPortoReferenciaId(d.ref().codigo());
        e.setCode(d.ref().codigo());
        e.setUnlocode(d.ref().codigo());
        e.setName(d.ref().nome());
        e.setCountry(d.ref().pais());
        e.setCity(d.city());
        e.setLatitude(d.latitude());
        e.setLongitude(d.longitude());
        e.setType(d.portType());
        e.setOperator(d.operator());
        e.setAnnualCapacity(d.annualCapacity());
        e.setOperationalStatus(d.operationalStatus());
        e.setOperatingHours(d.operatingHours());
        e.setBerthsCount(d.berthCount());
        e.setMaxDraft(d.maxDraft());
        e.setStorageCapacity(d.storageCapacity());
        e.setSilosCount(d.siloCount());
        e.setWarehousesCount(d.warehouseCount());
        e.setContainerYardCapacity(d.containerYardCapacity());
        e.setEquipment(json(d.equipment()));
        e.setDailyThroughput(d.dailyThroughput());
        e.setModalsServed(array(d.supportedModals()));
        e.setCustomsServices(array(d.customsServices()));
        e.setUpdatedBy(d.userId());
        e.setUpdatedAt(Instant.now());
    }

    private static String json(List<String> l) {
        try {
            return JSON.writeValueAsString(l == null ? List.of() : l);
        } catch (JsonProcessingException ex) {
            throw LogisticsException.unprocessable("VALIDATION_ERROR", "equipment", "equipment inválido");
        }
    }

    private static String[] array(List<String> l) {
        return l == null ? new String[0] : l.toArray(String[]::new);
    }
}
