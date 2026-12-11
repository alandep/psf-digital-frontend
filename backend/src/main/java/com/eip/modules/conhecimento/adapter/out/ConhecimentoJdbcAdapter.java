package com.eip.modules.conhecimento.adapter.out;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import com.eip.modules.conhecimento.domain.ConhecimentoPort;

/** Central de Conhecimento via JDBC: {@code conhecimento_artigo_global} (sem RLS, leitura) + tabelas do Tenant (RLS). */
@Repository
class ConhecimentoJdbcAdapter implements ConhecimentoPort {

    private static final String SELECT = "SELECT * FROM ("
            + "SELECT id, true AS global, tipo, titulo, resumo, conteudo, nivel, autor, tags, video_url, rota, 'MANUAL' AS origem,"
            + " 0::bigint AS version, updated_at FROM conhecimento_artigo_global"
            + " UNION ALL SELECT id, false, tipo, titulo, resumo, conteudo, nivel, autor, tags, video_url, rota, origem, version,"
            + " updated_at FROM conhecimento_artigo WHERE organization_id = ? AND publicado) a";

    private final JdbcTemplate jdbc;

    ConhecimentoJdbcAdapter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<Artigo> artigos(UUID org) {
        return jdbc.query(SELECT + " ORDER BY updated_at DESC", (rs, i) -> artigo(rs), org);
    }

    @Override
    public Optional<Artigo> artigo(UUID org, UUID id) {
        return jdbc.query(SELECT + " WHERE id = ?", (rs, i) -> artigo(rs), org, id).stream().findFirst();
    }

    @Override
    public Map<UUID, Estatistica> estatisticas(UUID org) {
        Map<UUID, long[]> v = new HashMap<>();
        jdbc.query("SELECT artigo_id, count(*) FROM conhecimento_visualizacao WHERE organization_id = ? GROUP BY artigo_id",
                rs -> {
                    v.put(rs.getObject(1, UUID.class), new long[] {rs.getLong(2)});
                }, org);
        Map<UUID, Estatistica> m = new HashMap<>();
        jdbc.query("SELECT artigo_id, avg(nota), count(*) FROM conhecimento_avaliacao WHERE organization_id = ? GROUP BY artigo_id",
                rs -> {
                    UUID id = rs.getObject(1, UUID.class);
                    long[] views = v.remove(id);
                    m.put(id, new Estatistica(views == null ? 0 : views[0], Math.round(rs.getDouble(2) * 10) / 10.0, rs.getLong(3)));
                }, org);
        v.forEach((id, n) -> m.put(id, new Estatistica(n[0], 0, 0)));
        return m;
    }

    @Override
    public Optional<Integer> minhaNota(UUID org, UUID usuario, UUID artigo) {
        return jdbc.query("SELECT nota FROM conhecimento_avaliacao WHERE organization_id = ? AND user_id = ? AND artigo_id = ?",
                (rs, i) -> rs.getInt(1), org, usuario, artigo).stream().findFirst();
    }

    @Override
    public void registrarVisualizacao(UUID org, UUID usuario, UUID artigo) {
        // Uma visualizacao por usuario/artigo a cada 30 minutos (evita inflar contagem com recarregamentos).
        jdbc.update("INSERT INTO conhecimento_visualizacao (id, organization_id, artigo_id, user_id, visto_em)"
                + " SELECT ?, ?, ?, ?, now() WHERE NOT EXISTS (SELECT 1 FROM conhecimento_visualizacao WHERE organization_id = ?"
                + " AND artigo_id = ? AND user_id = ? AND visto_em > now() - interval '30 minutes')", UUID.randomUUID(), org,
                artigo, usuario, org, artigo, usuario);
    }

    @Override
    public void avaliar(UUID org, UUID usuario, UUID artigo, int nota) {
        jdbc.update("INSERT INTO conhecimento_avaliacao (organization_id, artigo_id, user_id, nota, updated_at)"
                + " VALUES (?, ?, ?, ?, now()) ON CONFLICT (organization_id, artigo_id, user_id)"
                + " DO UPDATE SET nota = EXCLUDED.nota, updated_at = now()", org, artigo, usuario, nota);
    }

    @Override
    public void inserir(UUID org, UUID id, Gravacao g, UUID usuario) {
        jdbc.update("INSERT INTO conhecimento_artigo (id, organization_id, tipo, titulo, resumo, conteudo, nivel, autor, tags,"
                + " video_url, rota, publicado, origem, version, created_by, created_at, updated_at)"
                + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, true, ?, 0, ?, now(), now())", id, org, g.tipo(), g.titulo(),
                g.resumo(), g.conteudo(), g.nivel(), g.autor(), g.tags(), g.videoUrl(), g.rota(), g.origem(), usuario);
    }

    @Override
    public boolean atualizar(UUID org, UUID id, Gravacao g, long versao) {
        return jdbc.update("UPDATE conhecimento_artigo SET tipo = ?, titulo = ?, resumo = ?, conteudo = ?, nivel = ?, autor = ?,"
                + " tags = ?, video_url = ?, rota = ?, version = version + 1, updated_at = now()"
                + " WHERE organization_id = ? AND id = ? AND version = ?", g.tipo(), g.titulo(), g.resumo(), g.conteudo(),
                g.nivel(), g.autor(), g.tags(), g.videoUrl(), g.rota(), org, id, versao) == 1;
    }

    @Override
    public boolean remover(UUID org, UUID id) {
        boolean ok = jdbc.update("DELETE FROM conhecimento_artigo WHERE organization_id = ? AND id = ?", org, id) == 1;
        if (ok) {
            jdbc.update("DELETE FROM conhecimento_visualizacao WHERE organization_id = ? AND artigo_id = ?", org, id);
            jdbc.update("DELETE FROM conhecimento_avaliacao WHERE organization_id = ? AND artigo_id = ?", org, id);
        }
        return ok;
    }

    private static Artigo artigo(ResultSet rs) throws SQLException {
        return new Artigo(rs.getObject("id", UUID.class), rs.getBoolean("global"), rs.getString("tipo"), rs.getString("titulo"),
                rs.getString("resumo"), rs.getString("conteudo"), rs.getString("nivel"), rs.getString("autor"),
                rs.getString("tags"), rs.getString("video_url"), rs.getString("rota"), rs.getString("origem"),
                rs.getLong("version"), rs.getTimestamp("updated_at").toInstant());
    }
}
