package com.eip.modules.logistics.adapter.out.persistence;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import com.eip.modules.logistics.domain.port.out.EmbarqueIaConsultaPort;

/**
 * Adapter JDBC dos embarques ENTREGUE de uma rota. Executa na transacao do chamador (RLS) e
 * tambem filtra {@code organization_id}; todos os valores entram como parametros.
 */
@Repository
class EmbarqueIaConsultaJdbcAdapter implements EmbarqueIaConsultaPort {

    private static final String SQL = "SELECT e.id, e.porto_origem_id, e.porto_destino_id,"
            + " pd.name AS porto_destino_nome,"
            + " COALESCE(NULLIF(e.route_description, ''), '') AS rota,"
            + " e.transportadora_id, COALESCE(NULLIF(e.shipping_company, ''), t.name) AS transportadora_nome,"
            + " CASE WHEN (e.currency IS NULL OR e.currency = '' OR UPPER(e.currency) = 'BRL')"
            + "   AND (e.freight_cost IS NOT NULL OR e.insurance_cost IS NOT NULL OR e.port_charges IS NOT NULL)"
            + "   THEN COALESCE(e.freight_cost, 0) + COALESCE(e.insurance_cost, 0) + COALESCE(e.port_charges, 0)"
            + "   END AS custo_total_brl,"
            + " CASE WHEN e.etd IS NOT NULL AND e.ata IS NOT NULL THEN (e.ata - e.etd) END AS tempo_dias,"
            + " CASE WHEN e.eta IS NOT NULL AND e.ata IS NOT NULL THEN GREATEST(0, e.ata - e.eta) ELSE 0 END"
            + "   AS dias_atraso,"
            + " (e.eta IS NOT NULL AND e.ata IS NOT NULL) AS considerada,"
            + " (e.eta IS NOT NULL AND e.ata IS NOT NULL AND e.ata <= e.eta) AS no_prazo,"
            + " e.quantity, e.unit"
            + " FROM embarque e"
            + " LEFT JOIN transportadora t ON t.id = e.transportadora_id AND t.organization_id = e.organization_id"
            + " LEFT JOIN porto pd ON pd.id = e.porto_destino_id AND pd.organization_id = e.organization_id"
            + " WHERE e.organization_id = ? AND e.status = 'ENTREGUE'"
            + " AND e.porto_origem_id = ? AND e.porto_destino_id = ?"
            + " ORDER BY e.id";

    private final JdbcTemplate jdbc;

    EmbarqueIaConsultaJdbcAdapter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<EntregueRota> entreguesDaRota(UUID org, UUID portoOrigemId, UUID portoDestinoId) {
        return jdbc.query(SQL, (rs, i) -> {
            int tempo = rs.getInt("tempo_dias");
            Integer tempoDias = rs.wasNull() ? null : tempo;
            BigDecimal custo = rs.getBigDecimal("custo_total_brl");
            return new EntregueRota(
                    rs.getObject("id", UUID.class),
                    rs.getObject("porto_origem_id", UUID.class),
                    rs.getObject("porto_destino_id", UUID.class),
                    rs.getString("porto_destino_nome"),
                    rs.getString("rota"),
                    rs.getObject("transportadora_id", UUID.class),
                    rs.getString("transportadora_nome"),
                    custo, tempoDias, rs.getInt("dias_atraso"),
                    rs.getBoolean("no_prazo"), rs.getBoolean("considerada"),
                    rs.getBigDecimal("quantity"), rs.getString("unit"));
        }, org, portoOrigemId, portoDestinoId);
    }
}
