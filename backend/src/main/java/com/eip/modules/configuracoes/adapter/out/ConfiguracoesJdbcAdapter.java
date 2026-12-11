package com.eip.modules.configuracoes.adapter.out;

import java.sql.Timestamp;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import com.eip.modules.configuracoes.domain.ConfiguracoesPort;
import com.eip.platform.config.ConfiguracoesTenant;
import com.eip.platform.tenant.OrganizationContext;
import com.eip.platform.tenant.OrganizationContextHolder;

/**
 * Configuracoes por Tenant ({@code tenant_configuracao}, RLS). Tambem implementa {@link ConfiguracoesTenant} para os
 * demais modulos; o metodo e transacional para o RlsAspect aplicar o Tenant mesmo fora de outra transacao.
 */
@Repository
class ConfiguracoesJdbcAdapter implements ConfiguracoesPort, ConfiguracoesTenant {

    private final JdbcTemplate jdbc;

    ConfiguracoesJdbcAdapter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Map<String, Valor> valores(UUID org) {
        Map<String, Valor> m = new HashMap<>();
        jdbc.query("SELECT c.chave, c.valor, c.updated_at, u.email FROM tenant_configuracao c LEFT JOIN app_user u ON u.id = c.updated_by"
                + " WHERE c.organization_id = ?", rs -> {
                    Timestamp t = rs.getTimestamp(3);
                    m.put(rs.getString(1), new Valor(rs.getString(2), t == null ? null : t.toInstant(), rs.getString(4)));
                }, org);
        return m;
    }

    @Override
    public void gravar(UUID org, String chave, String valor, UUID usuario) {
        jdbc.update("INSERT INTO tenant_configuracao (organization_id, chave, valor, updated_by, updated_at) VALUES (?, ?, ?, ?, now())"
                + " ON CONFLICT (organization_id, chave) DO UPDATE SET valor = EXCLUDED.valor, updated_by = EXCLUDED.updated_by,"
                + " updated_at = now()", org, chave, valor, usuario);
    }

    @Override
    public void remover(UUID org, String chave) {
        jdbc.update("DELETE FROM tenant_configuracao WHERE organization_id = ? AND chave = ?", org, chave);
    }

    @Override
    public List<String> modelosIa() {
        return jdbc.queryForList("SELECT DISTINCT provider || ' \u00b7 ' || model FROM ai_model_config WHERE enabled ORDER BY 1",
                String.class);
    }

    @Override
    @Transactional(readOnly = true)
    public String valor(String chave, String padrao) {
        OrganizationContext ctx = OrganizationContextHolder.currentOrNull();
        if (ctx == null) {
            return padrao;
        }
        try {
            List<String> l = jdbc.queryForList("SELECT valor FROM tenant_configuracao WHERE organization_id = ? AND chave = ?",
                    String.class, ctx.organizationId().value(), chave);
            return l.isEmpty() ? padrao : l.get(0);
        } catch (RuntimeException e) {
            return padrao;
        }
    }
}
