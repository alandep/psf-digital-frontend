package com.eip.modules.customs.adapter.out.persistence;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import com.eip.modules.customs.api.DocumentosEmbarquePort;

/**
 * Adapter JDBC da leitura de documentos por embarque. Consultas fixas por tipo (tabela e colunas
 * sao constantes internas); os ids entram como parametro. Executa na transacao do chamador (RLS
 * FORCE) e filtra {@code organization_id} explicitamente.
 */
@Repository
class DocumentosEmbarqueJdbcAdapter implements DocumentosEmbarquePort {

    private static final Map<Tipo, String> SQL = new EnumMap<>(Tipo.class);

    static {
        SQL.put(Tipo.DUE, select("COALESCE(numero_oficial, reference)", "status", "NULL::date", "due_declaration"));
        SQL.put(Tipo.RE, select("re_number", "status", "NULL::date", "re_record"));
        SQL.put(Tipo.INVOICE, select("invoice_number", "status", "NULL::date", "commercial_invoice"));
        SQL.put(Tipo.PACKING_LIST, select("packing_list_number", "status", "NULL::date", "packing_list"));
        SQL.put(Tipo.BL, select("bl_number", "status", "NULL::date", "bill_of_lading"));
        SQL.put(Tipo.CERTIFICADO, select("certificate_number", "status", "expiry_date", "export_certificate"));
    }

    private record Achado(String numero, String status, LocalDate vigencia) {
    }

    private final JdbcTemplate jdbc;

    DocumentosEmbarqueJdbcAdapter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static String select(String numero, String status, String vigencia, String tabela) {
        return "SELECT id, " + numero + " AS numero, " + status + " AS status, " + vigencia
                + " AS vigencia FROM " + tabela + " WHERE organization_id = ? AND id = ANY (?)";
    }

    @Override
    public List<Documento> consultar(UUID org, Collection<Referencia> referencias) {
        List<Documento> out = new ArrayList<>();
        if (referencias == null || referencias.isEmpty()) {
            return out;
        }
        for (Tipo tipo : Tipo.values()) {
            List<Referencia> doTipo = referencias.stream()
                    .filter(r -> r.tipo() == tipo && r.documentoId() != null).toList();
            if (doTipo.isEmpty()) {
                continue;
            }
            UUID[] ids = doTipo.stream().map(Referencia::documentoId).distinct().toArray(UUID[]::new);
            Map<UUID, Achado> achados = new java.util.HashMap<>();
            jdbc.query(con -> {
                var ps = con.prepareStatement(SQL.get(tipo));
                ps.setObject(1, org);
                ps.setArray(2, con.createArrayOf("uuid", ids));
                return ps;
            }, rs -> {
                achados.put(rs.getObject("id", UUID.class), new Achado(rs.getString("numero"),
                        rs.getString("status"), rs.getObject("vigencia", LocalDate.class)));
            });
            for (Referencia r : doTipo) {
                Achado d = achados.get(r.documentoId());
                if (d != null) {
                    out.add(new Documento(r.chave(), tipo, d.numero(), d.status(), d.vigencia()));
                }
            }
        }
        return out;
    }
}
