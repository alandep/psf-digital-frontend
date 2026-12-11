package com.eip.modules.marketplace.adapter.out;

import java.sql.Timestamp;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import com.eip.modules.marketplace.domain.MarketplacePort;

/**
 * Marketplace via JDBC. Le {@code integration_credential} e {@code integration_check_result} (RLS) do Tenant atual;
 * {@code marketplace_avaliacao} nao tem RLS (agrega notas entre Tenants) e por isso grava sempre a org do contexto.
 */
@Repository
class MarketplaceJdbcAdapter implements MarketplacePort {

    private final JdbcTemplate jdbc;

    MarketplaceJdbcAdapter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Map<String, StatusIntegracao> integracoes(UUID org) {
        Set<String> cred = new HashSet<>(jdbc.queryForList(
                "SELECT DISTINCT provider FROM integration_credential WHERE organization_id = ?", String.class, org));
        Map<String, StatusIntegracao> m = new HashMap<>();
        jdbc.query("SELECT DISTINCT ON (provider) provider, status, tested_at, message FROM integration_check_result"
                + " WHERE organization_id = ? ORDER BY provider, tested_at DESC", rs -> {
                    Timestamp t = rs.getTimestamp(3);
                    String p = rs.getString(1);
                    m.put(p, new StatusIntegracao(p, cred.contains(p), rs.getString(2), t == null ? null : t.toInstant(),
                            rs.getString(4)));
                }, org);
        for (String p : cred) {
            m.putIfAbsent(p, new StatusIntegracao(p, true, null, null, null));
        }
        return m;
    }

    @Override
    public Map<String, Avaliacao> avaliacoes() {
        Map<String, Avaliacao> m = new HashMap<>();
        jdbc.query("SELECT conector, avg(nota), count(*) FROM marketplace_avaliacao GROUP BY conector",
                rs -> {
                    m.put(rs.getString(1), new Avaliacao(Math.round(rs.getDouble(2) * 10) / 10.0, rs.getLong(3)));
                });
        return m;
    }

    @Override
    public Map<String, Integer> minhasNotas(UUID org, UUID usuario) {
        Map<String, Integer> m = new HashMap<>();
        jdbc.query("SELECT conector, nota FROM marketplace_avaliacao WHERE organization_id = ? AND user_id = ?",
                rs -> {
                    m.put(rs.getString(1), rs.getInt(2));
                }, org, usuario);
        return m;
    }

    @Override
    public void avaliar(UUID org, UUID usuario, String conector, int nota) {
        jdbc.update("INSERT INTO marketplace_avaliacao (conector, organization_id, user_id, nota, updated_at)"
                + " VALUES (?, ?, ?, ?, now()) ON CONFLICT (conector, organization_id, user_id)"
                + " DO UPDATE SET nota = EXCLUDED.nota, updated_at = now()", conector, org, usuario, nota);
    }

    @Override
    public Set<String> interesses(UUID org) {
        return new HashSet<>(jdbc.queryForList("SELECT DISTINCT conector FROM marketplace_interesse WHERE organization_id = ?",
                String.class, org));
    }

    @Override
    public void registrarInteresse(UUID org, UUID usuario, String conector, boolean interesse) {
        if (interesse) {
            jdbc.update("INSERT INTO marketplace_interesse (organization_id, conector, user_id, created_at)"
                    + " VALUES (?, ?, ?, now()) ON CONFLICT DO NOTHING", org, conector, usuario);
        } else {
            jdbc.update("DELETE FROM marketplace_interesse WHERE organization_id = ? AND conector = ?", org, conector);
        }
    }

    @Override
    public boolean temExportacoes(UUID org) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM (SELECT 1 FROM export WHERE organization_id = ? LIMIT 1) q",
                Integer.class, org);
        return n != null && n > 0;
    }

    @Override
    public boolean temProdutosAgro(UUID org) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM (SELECT 1 FROM product WHERE organization_id = ?"
                + " AND substring(regexp_replace(COALESCE(ncm, ''), '\\D', '', 'g') from 1 for 2) BETWEEN '01' AND '24' LIMIT 1) q",
                Integer.class, org);
        return n != null && n > 0;
    }
}
