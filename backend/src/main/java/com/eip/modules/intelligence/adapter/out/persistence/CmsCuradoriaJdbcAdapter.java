package com.eip.modules.intelligence.adapter.out.persistence;

import com.eip.modules.intelligence.domain.port.out.CmsCuradoriaPort;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public class CmsCuradoriaJdbcAdapter implements CmsCuradoriaPort {

    private static final String COLS = """
            id, type, title, summary, content, source_name, source_url, country, sector, commodity, impact_level, ai_generated,
            ai_analysis, review_status, publication_status, published_at, scheduled_at, created_at, updated_at""";

    private final JdbcTemplate jdbc;

    public CmsCuradoriaJdbcAdapter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static Item map(ResultSet rs, int i) throws SQLException {
        return new Item(rs.getObject("id", UUID.class), rs.getString("type"), rs.getString("title"), rs.getString("summary"),
                rs.getString("content"), rs.getString("source_name"), rs.getString("source_url"), rs.getString("country"),
                rs.getString("sector"), rs.getString("commodity"), rs.getString("impact_level"), rs.getBoolean("ai_generated"),
                rs.getString("ai_analysis"), rs.getString("review_status"), rs.getString("publication_status"),
                rs.getObject("published_at", OffsetDateTime.class), rs.getObject("scheduled_at", OffsetDateTime.class),
                rs.getObject("created_at", OffsetDateTime.class), rs.getObject("updated_at", OffsetDateTime.class));
    }

    @Override
    public List<Item> listar() {
        return jdbc.query("SELECT " + COLS + " FROM intelligence_item ORDER BY COALESCE(updated_at, created_at) DESC LIMIT 1000",
                CmsCuradoriaJdbcAdapter::map);
    }

    @Override
    public Optional<Item> porId(UUID id) {
        return jdbc.query("SELECT " + COLS + " FROM intelligence_item WHERE id = ?", CmsCuradoriaJdbcAdapter::map, id).stream()
                .findFirst();
    }

    @Override
    public Contagens contagens() {
        return jdbc.queryForObject("""
                SELECT count(*) AS coletados,
                       count(DISTINCT (type, COALESCE(sector, ''), COALESCE(country, ''))) AS agrupados,
                       count(*) FILTER (WHERE ai_analysis IS NOT NULL AND ai_analysis <> '') AS analisados,
                       count(*) FILTER (WHERE publication_status = 'PUBLISHED') AS publicados,
                       count(*) FILTER (WHERE review_status IN ('REVIEW_REQUIRED', 'DRAFT')) AS aguardando,
                       count(*) FILTER (WHERE publication_status = 'SCHEDULED' AND scheduled_at IS NOT NULL) AS agendados
                  FROM intelligence_item""", (rs, i) -> new Contagens(rs.getLong("coletados"), rs.getLong("agrupados"),
                rs.getLong("analisados"), rs.getLong("publicados"), rs.getLong("aguardando"), rs.getLong("agendados")));
    }

    @Override
    public int agendar(UUID id, OffsetDateTime quando) {
        return jdbc.update("""
                UPDATE intelligence_item SET publication_status = 'SCHEDULED', scheduled_at = ?, updated_at = now()
                 WHERE id = ? AND review_status = 'APPROVED'""", quando, id);
    }

    @Override
    public int registrarAnalise(UUID id, String analise, String impacto) {
        return jdbc.update("""
                UPDATE intelligence_item SET ai_analysis = ?, impact_level = COALESCE(?, impact_level), ai_generated = true,
                       updated_at = now() WHERE id = ?""", analise, impacto, id);
    }

    @Override
    public int publicarAgendados(OffsetDateTime agora) {
        return jdbc.update("""
                UPDATE intelligence_item SET publication_status = 'PUBLISHED', published_at = scheduled_at, updated_at = now()
                 WHERE publication_status = 'SCHEDULED' AND review_status = 'APPROVED' AND scheduled_at IS NOT NULL
                   AND scheduled_at <= ?""", agora);
    }

    @Override
    public int retirarDaVitrine(UUID id) {
        return jdbc.update("""
                UPDATE intelligence_item SET publication_status = 'ARCHIVED', scheduled_at = NULL, updated_at = now()
                 WHERE id = ? AND (publication_status = 'PUBLISHED' OR scheduled_at IS NOT NULL)""", id);
    }
}
