package com.eip.modules.logistics.adapter.out.persistence;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import com.eip.modules.logistics.domain.model.LogisticsException;
import com.eip.modules.logistics.domain.model.NavioTipo;
import com.eip.modules.logistics.domain.model.UnidadeCapacidade;
import com.eip.modules.logistics.domain.port.out.NavioPort;

/**
 * Adapter JDBC do cadastro de navios. Roda na transacao do chamador (RLS FORCE aplicado) e filtra
 * {@code organization_id} explicitamente. Todas as consultas usam parametros.
 */
@Repository
class NavioJdbcAdapter implements NavioPort {

    static final String MSG_IMO_DUPLICADO = "IMO já cadastrado";
    static final String MSG_VERSAO = "O navio foi alterado por outro usuário. Recarregue e tente novamente.";

    private static final String SELECT = "SELECT n.id, n.name, n.imo, n.bandeira, c.name_pt AS flag_name,"
            + " n.bandeira_legado, n.tipo, n.capacidade, n.unidade_capacidade, n.transportadora_id,"
            + " t.name AS operador_nome, n.proprietario, n.ano_construcao, n.comprimento, n.boca, n.calado,"
            + " n.arqueacao_bruta, n.porte_bruto, n.numero_viagem, n.version, n.updated_at"
            + " FROM navio n LEFT JOIN country c ON c.alpha2 = n.bandeira"
            + " LEFT JOIN transportadora t ON t.id = n.transportadora_id";

    private final JdbcTemplate jdbc;

    NavioJdbcAdapter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<NavioLinha> listar(UUID org) {
        return jdbc.query(SELECT + " WHERE n.organization_id = ? ORDER BY lower(n.name), n.id",
                (rs, i) -> linha(rs), org);
    }

    @Override
    public Optional<NavioLinha> porId(UUID org, UUID id) {
        return jdbc.query(SELECT + " WHERE n.organization_id = ? AND n.id = ?", (rs, i) -> linha(rs), org, id)
                .stream().findFirst();
    }

    @Override
    public boolean existeImo(UUID org, String imo, UUID excluirId) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM navio WHERE organization_id = ? AND imo = ?"
                + " AND id <> ?", Integer.class, org, imo, excluirId);
        return n != null && n > 0;
    }

    @Override
    public boolean paisExiste(String alpha2) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM country WHERE alpha2 = ?", Integer.class, alpha2);
        return n != null && n > 0;
    }

    @Override
    public boolean operadorExiste(UUID org, UUID transportadoraId) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM transportadora WHERE organization_id = ? AND id = ?",
                Integer.class, org, transportadoraId);
        return n != null && n > 0;
    }

    @Override
    public void criar(Gravar d) {
        try {
            jdbc.update("INSERT INTO navio (id, organization_id, name, imo, bandeira, bandeira_legado, tipo,"
                    + " capacidade, unidade_capacidade, transportadora_id, proprietario, ano_construcao,"
                    + " comprimento, boca, calado, arqueacao_bruta, porte_bruto, numero_viagem, version,"
                    + " created_at, updated_at) VALUES (?, ?, ?, ?, ?, NULL, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 0,"
                    + " now(), now())",
                    d.id(), d.organizationId(), d.name(), d.imo(), d.flagCode(), d.tipo().name(), d.capacidade(),
                    d.unidade().name(), d.operadorId(), d.proprietario(), d.anoConstrucao(), d.comprimento(),
                    d.boca(), d.calado(), d.arqueacaoBruta(), d.porteBruto(), d.numeroViagem());
        } catch (DataIntegrityViolationException ex) {
            throw LogisticsException.conflict("CONFLICT", MSG_IMO_DUPLICADO);
        }
    }

    @Override
    public void atualizar(Gravar d, long versaoEsperada) {
        int n;
        try {
            n = jdbc.update("UPDATE navio SET name = ?, imo = ?, bandeira = ?, bandeira_legado = NULL, tipo = ?,"
                    + " capacidade = ?, unidade_capacidade = ?, transportadora_id = ?, numero_viagem = ?,"
                    + " proprietario = COALESCE(?, proprietario), ano_construcao = COALESCE(?, ano_construcao),"
                    + " comprimento = COALESCE(?, comprimento), boca = COALESCE(?, boca),"
                    + " calado = COALESCE(?, calado), arqueacao_bruta = COALESCE(?, arqueacao_bruta),"
                    + " porte_bruto = COALESCE(?, porte_bruto), version = version + 1, updated_at = now()"
                    + " WHERE id = ? AND organization_id = ? AND version = ?",
                    d.name(), d.imo(), d.flagCode(), d.tipo().name(), d.capacidade(), d.unidade().name(),
                    d.operadorId(), d.numeroViagem(), d.proprietario(), d.anoConstrucao(), d.comprimento(),
                    d.boca(), d.calado(), d.arqueacaoBruta(), d.porteBruto(), d.id(), d.organizationId(),
                    versaoEsperada);
        } catch (DataIntegrityViolationException ex) {
            throw LogisticsException.conflict("CONFLICT", MSG_IMO_DUPLICADO);
        }
        if (n == 0) {
            throw LogisticsException.conflict("VERSION_CONFLICT", MSG_VERSAO);
        }
    }

    @Override
    public Map<UUID, LocalDate> etaOriginal(UUID org, Collection<UUID> embarqueIds) {
        Map<UUID, LocalDate> out = new LinkedHashMap<>();
        if (embarqueIds == null || embarqueIds.isEmpty()) {
            return out;
        }
        String marks = String.join(",", embarqueIds.stream().map(x -> "?").toList());
        List<Object> args = new ArrayList<>();
        args.add(org);
        args.addAll(embarqueIds);
        jdbc.query("SELECT id, eta_original FROM embarque WHERE organization_id = ? AND eta_original IS NOT NULL"
                + " AND id IN (" + marks + ")", rs -> {
                    out.put(rs.getObject(1, UUID.class), rs.getObject(2, LocalDate.class));
                }, args.toArray());
        return out;
    }

    @Override
    public Map<UUID, String> nomesPortos(UUID org, Collection<UUID> portoIds) {
        Map<UUID, String> out = new LinkedHashMap<>();
        if (portoIds == null || portoIds.isEmpty()) {
            return out;
        }
        String marks = String.join(",", portoIds.stream().map(x -> "?").toList());
        List<Object> args = new ArrayList<>();
        args.add(org);
        args.addAll(portoIds);
        jdbc.query("SELECT id, name FROM porto WHERE organization_id = ? AND id IN (" + marks + ")",
                rs -> {
                    out.put(rs.getObject(1, UUID.class), rs.getString(2));
                }, args.toArray());
        return out;
    }

    @Override
    public Map<String, String> paisPorNomeDePorto(UUID org) {
        Map<String, String> out = new LinkedHashMap<>();
        jdbc.query("SELECT lower(p.name) AS k, COALESCE(c.name_pt, p.country) AS pais FROM porto p"
                + " LEFT JOIN country c ON c.alpha2 = upper(btrim(p.country)) WHERE p.organization_id = ?"
                + " ORDER BY p.id", rs -> {
                    String pais = rs.getString(2);
                    if (pais != null) {
                        out.putIfAbsent(rs.getString(1), pais);
                    }
                }, org);
        return out;
    }

    @Override
    public Map<UUID, List<ContainerVinculado>> containersPorEmbarque(UUID org, Collection<UUID> embarqueIds) {
        Map<UUID, List<ContainerVinculado>> out = new LinkedHashMap<>();
        if (embarqueIds == null || embarqueIds.isEmpty()) {
            return out;
        }
        String marks = String.join(",", embarqueIds.stream().map(x -> "?").toList());
        List<Object> args = new ArrayList<>();
        args.add(org);
        args.addAll(embarqueIds);
        jdbc.query("SELECT id, embarque_id, numero, COALESCE(tamanho, tipo) AS tamanho, status FROM container"
                + " WHERE organization_id = ? AND embarque_id IN (" + marks + ") ORDER BY numero, id",
                rs -> {
                    UUID embarque = rs.getObject(2, UUID.class);
                    out.computeIfAbsent(embarque, k -> new ArrayList<>()).add(new ContainerVinculado(
                            rs.getObject(1, UUID.class), embarque, rs.getString(3), rs.getString(4),
                            rs.getString(5)));
                }, args.toArray());
        return out;
    }

    private static NavioLinha linha(ResultSet rs) throws SQLException {
        Instant updated = rs.getTimestamp("updated_at") == null ? null : rs.getTimestamp("updated_at").toInstant();
        return new NavioLinha(
                rs.getObject("id", UUID.class), rs.getString("name"), rs.getString("imo"), rs.getString("bandeira"),
                rs.getString("flag_name"), rs.getString("bandeira_legado"), tipo(rs.getString("tipo")),
                rs.getBigDecimal("capacidade"), unidade(rs.getString("unidade_capacidade")),
                rs.getObject("transportadora_id", UUID.class), rs.getString("operador_nome"),
                rs.getString("proprietario"), (Integer) rs.getObject("ano_construcao"),
                rs.getBigDecimal("comprimento"), rs.getBigDecimal("boca"), rs.getBigDecimal("calado"),
                rs.getBigDecimal("arqueacao_bruta"), rs.getBigDecimal("porte_bruto"), rs.getString("numero_viagem"),
                rs.getLong("version"), updated);
    }

    private static NavioTipo tipo(String v) {
        try {
            return v == null ? null : NavioTipo.valueOf(v);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private static UnidadeCapacidade unidade(String v) {
        try {
            return v == null ? null : UnidadeCapacidade.valueOf(v);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }
}
