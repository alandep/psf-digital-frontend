package com.eip.modules.logistics.adapter.out.persistence;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import com.eip.modules.logistics.domain.port.out.PortoSimulacaoPort;

/**
 * Adapter JDBC das leituras da simulacao de exportacao. Executa na transacao do chamador (RLS FORCE
 * aplicado); {@code organization_id} tambem e filtrado explicitamente. Valores so como parametros.
 */
@Repository
class PortoSimulacaoJdbcAdapter implements PortoSimulacaoPort {

    private final JdbcTemplate jdbc;

    PortoSimulacaoJdbcAdapter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<ReferenciaPorto> referenciaPorto(String codigo) {
        return jdbc.query("SELECT codigo, nome FROM porto_referencia WHERE codigo = ?",
                (rs, i) -> new ReferenciaPorto(rs.getString("codigo"), rs.getString("nome")), codigo)
                .stream().findFirst();
    }

    @Override
    public boolean produtoExiste(UUID org, UUID produtoId) {
        Integer n = jdbc.queryForObject(
                "SELECT count(*) FROM product WHERE organization_id = ? AND id = ?", Integer.class, org, produtoId);
        return n != null && n > 0;
    }

    @Override
    public List<EmbarqueEntregueRota> entreguesDaRota(UUID org, String origemCodigo, String destinoCodigo) {
        return jdbc.query("SELECT e.id, h.id AS porto_id, COALESCE(pr.nome, h.name) AS porto_nome,"
                + " e.route_description, e.etd, e.eta, e.ata,"
                + " e.freight_cost, e.insurance_cost, e.port_charges, e.currency"
                + " FROM embarque e"
                + " JOIN porto po ON po.id = e.porto_origem_id AND po.organization_id = e.organization_id"
                + " JOIN porto pd ON pd.id = e.porto_destino_id AND pd.organization_id = e.organization_id"
                + " JOIN porto h ON h.id = COALESCE(e.transshipment_port_id, e.porto_origem_id)"
                + " AND h.organization_id = e.organization_id"
                + " LEFT JOIN porto_referencia pr ON pr.codigo = h.porto_referencia_id"
                + " WHERE e.organization_id = ? AND e.status = 'ENTREGUE'"
                + " AND po.porto_referencia_id = ? AND pd.porto_referencia_id = ?"
                + " ORDER BY e.id",
                (rs, i) -> linha(rs), org, origemCodigo, destinoCodigo);
    }

    private static EmbarqueEntregueRota linha(ResultSet rs) throws SQLException {
        return new EmbarqueEntregueRota(
                rs.getObject("id", UUID.class), rs.getObject("porto_id", UUID.class), rs.getString("porto_nome"),
                rs.getString("route_description"), rs.getObject("etd", LocalDate.class),
                rs.getObject("eta", LocalDate.class), rs.getObject("ata", LocalDate.class),
                rs.getBigDecimal("freight_cost"), rs.getBigDecimal("insurance_cost"),
                rs.getBigDecimal("port_charges"), rs.getString("currency"));
    }
}
