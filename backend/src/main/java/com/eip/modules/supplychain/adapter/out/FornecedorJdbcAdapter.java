package com.eip.modules.supplychain.adapter.out;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import com.eip.modules.supplychain.domain.FornecedorPort;

/** Fornecedores via JDBC (RLS FORCE + filtro {@code organization_id}). */
@Repository
class FornecedorJdbcAdapter implements FornecedorPort {

    private static final String SELECT = "SELECT f.id, f.razao_social, f.nome_fantasia, f.documento, f.pais,"
            + " COALESCE(p.name_pt, f.pais) AS pais_nome, f.cidade, f.categoria, f.status, f.contato_nome, f.email, f.telefone,"
            + " f.website, f.contratos_ativos, f.observacoes, f.version, f.created_at FROM fornecedor f"
            + " LEFT JOIN country p ON p.alpha2 = f.pais WHERE f.organization_id = ?";
    private static final String DOC = "upper(regexp_replace(COALESCE(%s, ''), '[^A-Za-z0-9]', '', 'g'))";

    private final JdbcTemplate jdbc;

    FornecedorJdbcAdapter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<Linha> listar(UUID org) {
        return jdbc.query(SELECT + " ORDER BY f.razao_social, f.id", (rs, i) -> linha(rs), org);
    }

    @Override
    public Optional<Linha> porId(UUID org, UUID id) {
        return jdbc.query(SELECT + " AND f.id = ?", (rs, i) -> linha(rs), org, id).stream().findFirst();
    }

    @Override
    public List<Indicadores> indicadores(UUID org, LocalDate desde) {
        Map<UUID, Object[]> m = new HashMap<>();
        jdbc.query("SELECT DISTINCT ON (fornecedor_id) fornecedor_id, data_auditoria, nota FROM fornecedor_avaliacao"
                + " WHERE organization_id = ? ORDER BY fornecedor_id, data_auditoria DESC, created_at DESC", rs -> {
                    Object[] a = slot(m, rs.getObject(1, UUID.class));
                    a[0] = rs.getObject(2, LocalDate.class);
                    a[1] = rs.getInt(3);
                }, org);
        jdbc.query("SELECT fornecedor_id, sum(entregas_total), sum(entregas_no_prazo) FROM fornecedor_avaliacao"
                + " WHERE organization_id = ? AND data_auditoria >= ? GROUP BY fornecedor_id", rs -> {
                    Object[] a = slot(m, rs.getObject(1, UUID.class));
                    a[2] = rs.getLong(2);
                    a[3] = rs.getLong(3);
                }, org, desde);
        jdbc.query("SELECT DISTINCT ON (f.id) f.id, s.risk_level FROM fornecedor f JOIN screening s"
                + " ON s.organization_id = f.organization_id AND " + DOC.formatted("s.document") + " = f.documento_chave"
                + " WHERE f.organization_id = ? AND s.risk_level IS NOT NULL ORDER BY f.id, s.created_at DESC", rs -> {
                    slot(m, rs.getObject(1, UUID.class))[4] = rs.getString(2);
                }, org);
        return m.entrySet().stream().map(e -> {
            Object[] a = e.getValue();
            return new Indicadores(e.getKey(), (LocalDate) a[0], (Integer) a[1], (Long) a[2], (Long) a[3], (String) a[4]);
        }).toList();
    }

    private static Object[] slot(Map<UUID, Object[]> m, UUID id) {
        return m.computeIfAbsent(id, k -> new Object[] {null, null, 0L, 0L, null});
    }

    @Override
    public List<Avaliacao> avaliacoes(UUID org, UUID fornecedorId) {
        return jdbc.query("SELECT a.id, a.data_auditoria, a.nota, a.entregas_total, a.entregas_no_prazo, a.observacoes,"
                + " u.name, a.created_at FROM fornecedor_avaliacao a LEFT JOIN app_user u ON u.id = a.usuario_id"
                + " WHERE a.organization_id = ? AND a.fornecedor_id = ? ORDER BY a.data_auditoria DESC, a.created_at DESC",
                (rs, i) -> new Avaliacao(rs.getObject(1, UUID.class), rs.getObject(2, LocalDate.class), rs.getInt(3),
                        rs.getInt(4), rs.getInt(5), rs.getString(6), rs.getString(7), rs.getTimestamp(8).toInstant()),
                org, fornecedorId);
    }

    @Override
    public boolean documentoExiste(UUID org, String chave, UUID excetoId) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM fornecedor WHERE organization_id = ? AND documento_chave = ?"
                + " AND (?::uuid IS NULL OR id <> ?::uuid)", Integer.class, org, chave, excetoId, excetoId);
        return n != null && n > 0;
    }

    @Override
    public Optional<String> paisPorNomeOuCodigo(String valor) {
        return jdbc.query("SELECT alpha2 FROM country WHERE alpha2 = upper(btrim(?)) OR lower(name_pt) = lower(btrim(?))"
                + " OR lower(name_en) = lower(btrim(?)) OR alpha3 = upper(btrim(?)) LIMIT 1", (rs, i) -> rs.getString(1),
                valor, valor, valor, valor).stream().findFirst();
    }

    @Override
    public void inserir(UUID org, UUID id, Gravacao g, UUID usuario) {
        jdbc.update("INSERT INTO fornecedor (id, organization_id, razao_social, nome_fantasia, documento, documento_chave, pais,"
                + " cidade, categoria, status, contato_nome, email, telefone, website, contratos_ativos, observacoes, version,"
                + " created_by, created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 0, ?, now(), now())",
                id, org, g.razaoSocial(), g.nomeFantasia(), g.documento(), g.documentoChave(), g.paisCodigo(), g.cidade(),
                g.categoria(), g.status(), g.contatoNome(), g.email(), g.telefone(), g.website(), g.contratosAtivos(),
                g.observacoes(), usuario);
    }

    @Override
    public boolean atualizar(UUID org, UUID id, Gravacao g, long versao) {
        return jdbc.update("UPDATE fornecedor SET razao_social = ?, nome_fantasia = ?, documento = ?, documento_chave = ?,"
                + " pais = ?, cidade = ?, categoria = ?, status = ?, contato_nome = ?, email = ?, telefone = ?, website = ?,"
                + " contratos_ativos = ?, observacoes = ?, version = version + 1, updated_at = now()"
                + " WHERE organization_id = ? AND id = ? AND version = ?", g.razaoSocial(), g.nomeFantasia(), g.documento(),
                g.documentoChave(), g.paisCodigo(), g.cidade(), g.categoria(), g.status(), g.contatoNome(), g.email(),
                g.telefone(), g.website(), g.contratosAtivos(), g.observacoes(), org, id, versao) == 1;
    }

    @Override
    public void inserirAvaliacao(UUID org, UUID fornecedorId, LocalDate data, int nota, int total, int noPrazo, String obs,
            UUID usuario) {
        jdbc.update("INSERT INTO fornecedor_avaliacao (id, organization_id, fornecedor_id, data_auditoria, nota,"
                + " entregas_total, entregas_no_prazo, observacoes, usuario_id, created_at)"
                + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, now())", UUID.randomUUID(), org, fornecedorId, data, nota, total,
                noPrazo, obs, usuario);
    }

    @Override
    public boolean remover(UUID org, UUID id) {
        return jdbc.update("DELETE FROM fornecedor WHERE organization_id = ? AND id = ?", org, id) == 1;
    }

    private static Linha linha(ResultSet rs) throws SQLException {
        Timestamp t = rs.getTimestamp("created_at");
        return new Linha(rs.getObject("id", UUID.class), rs.getString("razao_social"), rs.getString("nome_fantasia"),
                rs.getString("documento"), rs.getString("pais"), rs.getString("pais_nome"), rs.getString("cidade"),
                rs.getString("categoria"), rs.getString("status"), rs.getString("contato_nome"), rs.getString("email"),
                rs.getString("telefone"), rs.getString("website"), rs.getInt("contratos_ativos"), rs.getString("observacoes"),
                rs.getLong("version"), t == null ? null : t.toInstant());
    }
}
