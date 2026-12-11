package com.eip.modules.cms.adapter.out.persistence;

import com.eip.modules.cms.domain.port.out.PublicidadeGestaoPort;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public class PublicidadeGestaoJdbcAdapter implements PublicidadeGestaoPort {

    private static final String ANUNC = """
            id, legal_name, trade_name, cnpj, website, contact_name, contact_email, contact_phone, status, created_at""";
    private static final String CAMP = """
            SELECT c.id, c.advertiser_id, a.trade_name, c.name, c.placement, c.start_at, c.end_at, c.status, c.target_url, c.headline,
                   c.description, c.cta_label, c.pricing_model, c.unit_price, c.impressions, c.clicks, c.updated_at
              FROM ad_campaign c LEFT JOIN advertiser a ON a.id = c.advertiser_id""";

    private final NamedParameterJdbcTemplate jdbc;

    public PublicidadeGestaoJdbcAdapter(JdbcTemplate jdbc) {
        this.jdbc = new NamedParameterJdbcTemplate(jdbc);
    }

    private static Anunciante anunc(ResultSet rs, int i) throws SQLException {
        return new Anunciante(rs.getObject("id", UUID.class), rs.getString("legal_name"), rs.getString("trade_name"), rs.getString("cnpj"),
                rs.getString("website"), rs.getString("contact_name"), rs.getString("contact_email"), rs.getString("contact_phone"),
                rs.getString("status"), rs.getObject("created_at", OffsetDateTime.class));
    }

    private static Campanha camp(ResultSet rs, int i) throws SQLException {
        return new Campanha(rs.getObject("id", UUID.class), rs.getObject("advertiser_id", UUID.class), rs.getString("trade_name"),
                rs.getString("name"), rs.getString("placement"), rs.getObject("start_at", LocalDate.class),
                rs.getObject("end_at", LocalDate.class), rs.getString("status"), rs.getString("target_url"), rs.getString("headline"),
                rs.getString("description"), rs.getString("cta_label"), rs.getString("pricing_model"), rs.getBigDecimal("unit_price"),
                rs.getLong("impressions"), rs.getLong("clicks"), rs.getObject("updated_at", OffsetDateTime.class));
    }

    private static MapSqlParameterSource p(UUID id, DadosAnunciante d) {
        return new MapSqlParameterSource("id", id).addValue("rs", d.razaoSocial()).addValue("nf", d.nomeFantasia())
                .addValue("cnpj", d.cnpj()).addValue("site", d.site()).addValue("cn", d.contatoNome()).addValue("ce", d.contatoEmail())
                .addValue("ct", d.contatoTelefone());
    }

    private static MapSqlParameterSource p(UUID id, DadosCampanha d) {
        return new MapSqlParameterSource("id", id).addValue("adv", d.anuncianteId()).addValue("nome", d.nome())
                .addValue("pos", d.posicionamento()).addValue("ini", d.inicio()).addValue("fim", d.fim()).addValue("url", d.urlDestino())
                .addValue("tit", d.titulo()).addValue("desc", d.descricao()).addValue("cta", d.cta()).addValue("mod", d.modelo())
                .addValue("preco", d.precoUnitario());
    }

    @Override
    public List<Anunciante> anunciantes() {
        return jdbc.query("SELECT " + ANUNC + " FROM advertiser ORDER BY status, trade_name", PublicidadeGestaoJdbcAdapter::anunc);
    }

    @Override
    public Optional<Anunciante> anunciante(UUID id) {
        return jdbc.query("SELECT " + ANUNC + " FROM advertiser WHERE id = :id", new MapSqlParameterSource("id", id),
                PublicidadeGestaoJdbcAdapter::anunc).stream().findFirst();
    }

    @Override
    public boolean cnpjEmUso(String cnpj, UUID ignorar) {
        Integer n = jdbc.queryForObject("""
                SELECT count(*) FROM advertiser WHERE regexp_replace(COALESCE(cnpj, ''), '\\D', '', 'g') = :c
                   AND (CAST(:id AS uuid) IS NULL OR id <> :id)""", new MapSqlParameterSource("c", cnpj).addValue("id", ignorar),
                Integer.class);
        return n != null && n > 0;
    }

    @Override
    public UUID inserirAnunciante(DadosAnunciante d) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO advertiser (id, legal_name, trade_name, cnpj, website, contact_name, contact_email, contact_phone, status)
                VALUES (:id, :rs, :nf, :cnpj, :site, :cn, :ce, :ct, 'ACTIVE')""", p(id, d));
        return id;
    }

    @Override
    public void atualizarAnunciante(UUID id, DadosAnunciante d) {
        jdbc.update("""
                UPDATE advertiser SET legal_name = :rs, trade_name = :nf, cnpj = :cnpj, website = :site, contact_name = :cn,
                       contact_email = :ce, contact_phone = :ct WHERE id = :id""", p(id, d));
    }

    @Override
    public void statusAnunciante(UUID id, String status) {
        jdbc.update("UPDATE advertiser SET status = :s WHERE id = :id", new MapSqlParameterSource("id", id).addValue("s", status));
    }

    @Override
    public List<Campanha> campanhas() {
        return jdbc.query(CAMP + " ORDER BY c.start_at DESC NULLS LAST, c.name", PublicidadeGestaoJdbcAdapter::camp);
    }

    @Override
    public Optional<Campanha> campanha(UUID id) {
        return jdbc.query(CAMP + " WHERE c.id = :id", new MapSqlParameterSource("id", id), PublicidadeGestaoJdbcAdapter::camp).stream()
                .findFirst();
    }

    @Override
    public UUID inserirCampanha(DadosCampanha d) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO ad_campaign (id, advertiser_id, name, placement, start_at, end_at, status, target_url, headline, description,
                       cta_label, pricing_model, unit_price, updated_at)
                VALUES (:id, :adv, :nome, :pos, :ini, :fim, 'DRAFT', :url, :tit, :desc, :cta, :mod, :preco, now())""", p(id, d));
        return id;
    }

    @Override
    public void atualizarCampanha(UUID id, DadosCampanha d) {
        jdbc.update("""
                UPDATE ad_campaign SET advertiser_id = :adv, name = :nome, placement = :pos, start_at = :ini, end_at = :fim,
                       target_url = :url, headline = :tit, description = :desc, cta_label = :cta, pricing_model = :mod,
                       unit_price = :preco, updated_at = now() WHERE id = :id""", p(id, d));
    }

    @Override
    public int transicao(UUID id, List<String> de, String para) {
        return jdbc.update("UPDATE ad_campaign SET status = :para, updated_at = now() WHERE id = :id AND status IN (:de)",
                new MapSqlParameterSource("id", id).addValue("de", de).addValue("para", para));
    }

    @Override
    public Optional<Anuncio> proximoAnuncio(String posicionamento, LocalDate hoje) {
        return jdbc.query("""
                SELECT c.id, a.trade_name, c.headline, c.description, c.cta_label FROM ad_campaign c
                  JOIN advertiser a ON a.id = c.advertiser_id AND a.status = 'ACTIVE'
                 WHERE c.status = 'ACTIVE' AND c.placement = :pos AND c.headline IS NOT NULL AND c.target_url IS NOT NULL
                   AND (c.start_at IS NULL OR c.start_at <= :hoje) AND (c.end_at IS NULL OR c.end_at >= :hoje)
                 ORDER BY c.impressions, random() LIMIT 1""", new MapSqlParameterSource("pos", posicionamento).addValue("hoje", hoje),
                (rs, i) -> new Anuncio(rs.getObject("id", UUID.class), rs.getString("trade_name"), rs.getString("headline"),
                        rs.getString("description"), rs.getString("cta_label"))).stream().findFirst();
    }

    @Override
    public void registrarImpressao(UUID id) {
        jdbc.update("UPDATE ad_campaign SET impressions = impressions + 1 WHERE id = :id AND status = 'ACTIVE'",
                new MapSqlParameterSource("id", id));
    }

    @Override
    public Optional<String> registrarClique(UUID id) {
        return jdbc.query("""
                UPDATE ad_campaign SET clicks = clicks + 1 WHERE id = :id AND status = 'ACTIVE' AND target_url IS NOT NULL
                RETURNING target_url""", new MapSqlParameterSource("id", id), (rs, i) -> rs.getString(1)).stream().findFirst();
    }

    @Override
    public int encerrarVencidas(LocalDate hoje) {
        return jdbc.update("UPDATE ad_campaign SET status = 'ENDED', updated_at = now() WHERE status IN ('ACTIVE','PAUSED') "
                + "AND end_at < :hoje", new MapSqlParameterSource("hoje", hoje));
    }
}
