package com.eip.modules.logistics.adapter.out.persistence;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import com.eip.modules.logistics.domain.port.out.TransportadoraSimulacaoPort;

/**
 * JDBC adapter of the transport simulation reads. Runs in the caller's transaction (RLS FORCE
 * already applied); {@code organization_id} is also filtered explicitly. Values only as
 * parameters.
 */
@Repository
class TransportadoraSimulacaoJdbcAdapter implements TransportadoraSimulacaoPort {

    private final JdbcTemplate jdbc;

    TransportadoraSimulacaoJdbcAdapter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public boolean portoDoTenant(UUID org, UUID portoId) {
        return existe("SELECT 1 FROM porto WHERE organization_id = ? AND id = ?", org, portoId);
    }

    @Override
    public boolean produtoDoTenant(UUID org, UUID produtoId) {
        return existe("SELECT 1 FROM product WHERE organization_id = ? AND id = ?", org, produtoId);
    }

    @Override
    public List<EntregaRotaLinha> entregasDaRota(UUID org, UUID origem, UUID destino, String modal) {
        return jdbc.query("SELECT e.transportadora_id, COALESCE(NULLIF(t.legal_name, ''), t.name) AS nome,"
                + " t.status AS transportadora_status, e.etd, e.eta, e.ata, e.quantity, e.unit,"
                + " e.freight_cost, e.currency"
                + " FROM embarque e"
                + " JOIN transportadora t ON t.id = e.transportadora_id AND t.organization_id = e.organization_id"
                + " WHERE e.organization_id = ? AND e.status = 'ENTREGUE' AND t.status = 'ATIVA'"
                + " AND e.porto_origem_id = ? AND e.porto_destino_id = ? AND upper(e.modal) = ?",
                (rs, i) -> new EntregaRotaLinha(
                        rs.getObject("transportadora_id", UUID.class), rs.getString("nome"),
                        rs.getString("transportadora_status"), rs.getObject("etd", LocalDate.class),
                        rs.getObject("eta", LocalDate.class), rs.getObject("ata", LocalDate.class),
                        rs.getBigDecimal("quantity"), rs.getString("unit"),
                        rs.getBigDecimal("freight_cost"), rs.getString("currency")),
                org, origem, destino, modal);
    }

    private boolean existe(String sql, UUID org, UUID id) {
        return !jdbc.queryForList(sql, Integer.class, org, id).isEmpty();
    }
}
