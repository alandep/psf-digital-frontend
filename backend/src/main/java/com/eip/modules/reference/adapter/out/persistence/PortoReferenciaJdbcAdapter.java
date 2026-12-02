package com.eip.modules.reference.adapter.out.persistence;

import java.util.List;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import com.eip.modules.reference.domain.port.in.ConsultarReferenciasUseCase.PortoView;
import com.eip.modules.reference.domain.port.out.PortoReferenciaPort;

import lombok.RequiredArgsConstructor;

/**
 * Leitura JDBC de {@code porto_referencia} (global) e {@code porto} (tenant, RLS).
 * JDBC evita depender da entidade do módulo logistics.
 */
@Component
@RequiredArgsConstructor
public class PortoReferenciaJdbcAdapter implements PortoReferenciaPort {

    private final JdbcTemplate jdbc;

    @Override
    public List<PortoView> globais(String tipo) {
        String sql = "SELECT codigo, nome, pais, modal FROM porto_referencia WHERE ativo = true"
                + (tipo != null ? " AND tipo IN (?, 'AMBOS')" : "");
        Object[] args = tipo != null ? new Object[] {tipo} : new Object[0];
        return jdbc.query(sql, (rs, i) -> new PortoView(
                rs.getString("codigo"), rs.getString("nome"), rs.getString("pais"),
                rs.getString("modal"), "REFERENCIA"), args);
    }

    @Override
    public List<PortoView> daOrganizacao() {
        // RLS filtra por organization_id da sessão atual.
        return jdbc.query("SELECT code, name, country FROM porto WHERE name IS NOT NULL",
                (rs, i) -> {
                    String code = rs.getString("code");
                    String name = rs.getString("name");
                    String country = rs.getString("country");
                    return new PortoView(code != null && !code.isBlank() ? code : name, name,
                            country != null && country.length() == 2 ? country.toUpperCase() : country,
                            null, "EMPRESA");
                });
    }
}
