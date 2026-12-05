package com.eip.modules.export.adapter.out.persistence;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import com.eip.modules.compliance.api.ExportacaoLeituraPort;

/**
 * Adapter JDBC da leitura de exportacoes. Consultas fixas com parametros; executa na transacao do
 * chamador (RLS FORCE) e filtra {@code organization_id} explicitamente.
 */
@Repository
class ExportacaoLeituraJdbcAdapter implements ExportacaoLeituraPort {

    private static final String SELECT = "SELECT e.id, e.reference, e.destination_country, e.customer_id,"
            + " c.name AS customer_name, e.status, e.shipped FROM export e"
            + " LEFT JOIN customer c ON c.id = e.customer_id AND c.organization_id = e.organization_id"
            + " WHERE e.organization_id = ?";

    private record Cabecalho(UUID id, String referencia, String pais, UUID clienteId, String cliente,
            String status, boolean embarcada) {
    }

    private final JdbcTemplate jdbc;

    ExportacaoLeituraJdbcAdapter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<Exportacao> porId(UUID org, UUID id) {
        List<Cabecalho> cab = jdbc.query(SELECT + " AND e.id = ?", (rs, i) -> cabecalho(rs), org, id);
        return montar(org, cab).stream().findFirst();
    }

    @Override
    public List<Opcao> opcoes(UUID org) {
        return jdbc.query("SELECT e.id, e.reference, c.name AS customer_name FROM export e"
                + " LEFT JOIN customer c ON c.id = e.customer_id AND c.organization_id = e.organization_id"
                + " WHERE e.organization_id = ? ORDER BY e.created_at DESC",
                (rs, i) -> new Opcao(rs.getObject("id", UUID.class), rs.getString("reference"),
                        rs.getString("customer_name")), org);
    }

    @Override
    public List<Exportacao> naoConcluidas(UUID org) {
        List<Cabecalho> cab = jdbc.query(SELECT + " AND e.shipped = false AND e.status <> 'CANCELADA'"
                + " ORDER BY e.created_at DESC", (rs, i) -> cabecalho(rs), org);
        return montar(org, cab);
    }

    private static Cabecalho cabecalho(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new Cabecalho(rs.getObject("id", UUID.class), rs.getString("reference"),
                rs.getString("destination_country"), rs.getObject("customer_id", UUID.class),
                rs.getString("customer_name"), rs.getString("status"), rs.getBoolean("shipped"));
    }

    private List<Exportacao> montar(UUID org, List<Cabecalho> cabecalhos) {
        if (cabecalhos.isEmpty()) {
            return List.of();
        }
        UUID[] ids = cabecalhos.stream().map(Cabecalho::id).toArray(UUID[]::new);
        Map<UUID, List<Item>> itens = new HashMap<>();
        jdbc.query(con -> {
            var ps = con.prepareStatement("SELECT i.export_id, i.product_id, p.description, p.ncm"
                    + " FROM export_item i LEFT JOIN product p ON p.id = i.product_id"
                    + " AND p.organization_id = i.organization_id"
                    + " WHERE i.organization_id = ? AND i.export_id = ANY (?)");
            ps.setObject(1, org);
            ps.setArray(2, con.createArrayOf("uuid", ids));
            return ps;
        }, rs -> {
            itens.computeIfAbsent(rs.getObject("export_id", UUID.class), k -> new ArrayList<>())
                    .add(new Item(rs.getObject("product_id", UUID.class), rs.getString("description"),
                            rs.getString("ncm")));
        });
        List<Exportacao> out = new ArrayList<>();
        for (Cabecalho c : cabecalhos) {
            out.add(new Exportacao(c.id(), c.referencia(), c.pais(), c.clienteId(), c.cliente(), c.status(),
                    c.embarcada(), List.copyOf(itens.getOrDefault(c.id(), List.of()))));
        }
        return out;
    }
}
