package com.eip.modules.bi.adapter.out.persistence;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import com.eip.modules.bi.domain.CatalogoExplorer.Consulta;
import com.eip.modules.bi.domain.port.out.ExplorerPort;

/**
 * SQL do Data Explorer montado so com fragmentos fixos deste adapter (whitelist por codigo do catalogo); valores de
 * filtro e datas vao como parametros. RLS FORCE + filtro {@code organization_id}.
 */
@Repository
class ExplorerJdbcAdapter implements ExplorerPort {

    private record Fonte(String from, String data, Map<String, String> dims, Map<String, String> campos) {
    }

    private static final Map<String, Fonte> FONTES = Map.of(
            "EXPORTACOES", new Fonte("export e LEFT JOIN customer c ON c.id = e.customer_id AND c.organization_id = e.organization_id"
                    + " LEFT JOIN country p ON p.alpha2 = upper(btrim(e.destination_country))"
                    + " LEFT JOIN LATERAL (SELECT COALESCE(pr.name, pr.description, i.description) AS nome FROM export_item i"
                    + "   LEFT JOIN product pr ON pr.id = i.product_id AND pr.organization_id = i.organization_id"
                    + "   WHERE i.export_id = e.id AND i.organization_id = e.organization_id"
                    + "   ORDER BY i.quantity * COALESCE(i.unit_price, 0) DESC NULLS LAST LIMIT 1) it ON true"
                    + " WHERE e.organization_id = ? AND e.status <> 'CANCELADA'", "e.created_at::date",
                    Map.of("PAIS_DESTINO", "COALESCE(p.name_pt, e.destination_country)", "CLIENTE", "c.name",
                            "PRODUTO", "it.nome", "STATUS", "e.status", "INCOTERM", "e.incoterm", "MOEDA", "e.currency",
                            "MES", "to_char(e.created_at, 'YYYY-MM')"),
                    Map.of("VALOR", "e.total_amount", "CUSTO", "e.total_cost", "MARGEM", "(e.total_amount - e.total_cost)")),
            "EMBARQUES", new Fonte("embarque b LEFT JOIN transportadora t ON t.id = b.transportadora_id"
                    + " LEFT JOIN porto po ON po.id = b.porto_origem_id LEFT JOIN porto pd ON pd.id = b.porto_destino_id"
                    + " WHERE b.organization_id = ? AND b.status <> 'CANCELADO'", "b.etd",
                    Map.of("ARMADOR", "COALESCE(NULLIF(btrim(b.shipping_company), ''), t.name)", "PORTO_ORIGEM", "po.name",
                            "PORTO_DESTINO", "pd.name", "STATUS", "b.status", "MODAL", "b.modal",
                            "MES", "to_char(b.etd, 'YYYY-MM')"),
                    Map.of("FRETE", "b.freight_cost", "SEGURO", "b.insurance_cost", "TAXAS_PORTUARIAS", "b.port_charges",
                            "QUANTIDADE", "b.quantity")),
            "FINANCEIRO", new Fonte("pagamento g WHERE g.organization_id = ? AND g.status <> 'CANCELADO'", "g.due_date",
                    Map.of("MOEDA", "g.currency", "TIPO", "g.tipo", "STATUS", "g.status",
                            "CONTRAPARTE", "NULLIF(btrim(g.contraparte), '')", "MES", "to_char(g.due_date, 'YYYY-MM')"),
                    Map.of("VALOR", "g.amount")));

    private final JdbcTemplate jdbc;

    ExplorerJdbcAdapter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<Linha> executar(UUID org, Consulta c) {
        Fonte f = FONTES.get(c.dataset());
        String dim = f.dims().get(c.dimensao());
        String campo = c.campo() == null ? null : f.campos().get(c.campo());
        if (dim == null || (campo == null && c.agregacao() != com.eip.modules.bi.domain.CatalogoExplorer.Agregacao.CONTAGEM)) {
            throw new IllegalArgumentException("Consulta fora do cat\u00e1logo");
        }
        String agg = switch (c.agregacao()) {
            case CONTAGEM -> "count(*)";
            case SOMA -> "sum(" + campo + ")";
            case MEDIA -> "avg(" + campo + ")";
            case MINIMO -> "min(" + campo + ")";
            case MAXIMO -> "max(" + campo + ")";
        };
        List<Object> args = new ArrayList<>();
        args.add(org);
        StringBuilder sql = new StringBuilder("SELECT COALESCE(" + dim + "::text, '(n\u00e3o informado)') AS rotulo, " + agg
                + " AS valor FROM " + f.from());
        if (c.filtroDimensao() != null && c.filtroValor() != null) {
            sql.append(" AND ").append(f.dims().get(c.filtroDimensao())).append("::text = ?");
            args.add(c.filtroValor());
        }
        if (c.dataInicio() != null) {
            sql.append(" AND ").append(f.data()).append(" >= ?");
            args.add(c.dataInicio());
        }
        if (c.dataFim() != null) {
            sql.append(" AND ").append(f.data()).append(" <= ?");
            args.add(c.dataFim());
        }
        if (campo != null) {
            sql.append(" AND ").append(campo).append(" IS NOT NULL");
        }
        sql.append(" GROUP BY 1 ORDER BY ").append("MES".equals(c.dimensao()) ? "1" : "2 DESC NULLS LAST, 1").append(" LIMIT ?");
        args.add(c.limite());
        return jdbc.query(sql.toString(), (rs, i) -> new Linha(rs.getString(1), rs.getBigDecimal(2)), args.toArray());
    }

    @Override
    public List<String> valores(UUID org, String dataset, String dimensao) {
        Fonte f = FONTES.get(dataset);
        String dim = f == null ? null : f.dims().get(dimensao);
        if (dim == null) {
            return List.of();
        }
        return jdbc.queryForList("SELECT DISTINCT " + dim + "::text FROM " + f.from() + " AND " + dim + " IS NOT NULL ORDER BY 1"
                + " LIMIT 200", String.class, org);
    }
}
