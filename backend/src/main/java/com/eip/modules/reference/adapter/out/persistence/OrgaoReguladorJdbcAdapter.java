package com.eip.modules.reference.adapter.out.persistence;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import com.eip.modules.reference.api.OrgaoReguladorPort;

/**
 * Adapter JDBC do catalogo {@code orgao_regulador}. Executa na transacao do chamador (RLS FORCE)
 * e filtra a organizacao explicitamente; linhas globais tem {@code organization_id} nulo.
 */
@Repository
class OrgaoReguladorJdbcAdapter implements OrgaoReguladorPort {

    private static final String SELECT = "SELECT id, sigla, nome, pais_codigo, tipo, integracao, "
            + "(organization_id IS NULL) AS global FROM orgao_regulador "
            + "WHERE (organization_id IS NULL OR organization_id = ?)";

    private static final RowMapper<Orgao> MAPPER = (rs, i) -> new Orgao(
            rs.getObject("id", UUID.class), rs.getString("sigla"), rs.getString("nome"),
            rs.getString("pais_codigo"), rs.getString("tipo"),
            Integracao.valueOf(rs.getString("integracao")), rs.getBoolean("global"));

    private final JdbcTemplate jdbc;

    OrgaoReguladorJdbcAdapter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<Orgao> listar(UUID org) {
        return jdbc.query(SELECT + " ORDER BY upper(sigla)", MAPPER, org);
    }

    @Override
    public Optional<Orgao> porId(UUID org, UUID id) {
        return jdbc.query(SELECT + " AND id = ?", MAPPER, org, id).stream().findFirst();
    }
}
