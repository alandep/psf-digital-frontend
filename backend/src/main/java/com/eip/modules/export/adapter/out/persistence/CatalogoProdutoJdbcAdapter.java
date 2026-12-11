package com.eip.modules.export.adapter.out.persistence;

import com.eip.modules.export.domain.port.out.CatalogoProdutoPort;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

/** Leitura/escrita do catalogo em {@code product} (RLS por organizacao; filtros explicitos por {@code organization_id}). */
@Component
public class CatalogoProdutoJdbcAdapter implements CatalogoProdutoPort {

    private static final String COLS = """
            id, code, name, description, ncm, hs_code, commodity_type, scientific_name, origin_country, unit, standard_price, currency,
            status, ai_generated, ai_confidence, dados::text AS dados, version, created_at, updated_at, created_by""";

    private final NamedParameterJdbcTemplate jdbc;

    public CatalogoProdutoJdbcAdapter(JdbcTemplate jdbc) {
        this.jdbc = new NamedParameterJdbcTemplate(jdbc);
    }

    private static Linha map(ResultSet rs, int i) throws SQLException {
        return new Linha(rs.getObject("id", UUID.class), rs.getString("code"), rs.getString("name"), rs.getString("description"),
                rs.getString("ncm"), rs.getString("hs_code"), rs.getString("commodity_type"), rs.getString("scientific_name"),
                rs.getString("origin_country"), rs.getString("unit"), rs.getBigDecimal("standard_price"), rs.getString("currency"),
                rs.getString("status"), rs.getBoolean("ai_generated"), (Integer) rs.getObject("ai_confidence"), rs.getString("dados"),
                rs.getLong("version"), rs.getObject("created_at", OffsetDateTime.class), rs.getObject("updated_at", OffsetDateTime.class),
                rs.getObject("created_by", UUID.class));
    }

    private static MapSqlParameterSource p(UUID org, UUID id, Chaves c) {
        return new MapSqlParameterSource("org", org).addValue("id", id).addValue("code", c.codigo()).addValue("name", c.nome())
                .addValue("desc", c.descricao() == null ? c.nome() : c.descricao()).addValue("ncm", c.ncm()).addValue("hs", c.hs())
                .addValue("com", c.commodity()).addValue("sci", c.nomeCientifico()).addValue("pais", c.paisOrigem())
                .addValue("unit", c.unidade()).addValue("preco", c.preco()).addValue("moeda", c.moeda()).addValue("status", c.status())
                .addValue("ia", c.iaGerado()).addValue("conf", c.iaConfianca());
    }

    @Override
    public List<Linha> listar(UUID org, String busca, String status) {
        var p = new MapSqlParameterSource("org", org).addValue("status", status)
                .addValue("q", busca == null ? null : "%" + busca.toLowerCase(Locale.ROOT) + "%");
        return jdbc.query("SELECT " + COLS + """
                 FROM product WHERE organization_id = :org AND deleted_at IS NULL
                   AND (CAST(:status AS text) IS NULL OR status = :status)
                   AND (CAST(:q AS text) IS NULL OR lower(COALESCE(code,'') || ' ' || COALESCE(name,'') || ' ' || COALESCE(description,'')
                        || ' ' || COALESCE(ncm,'') || ' ' || COALESCE(scientific_name,'')) LIKE :q)
                 ORDER BY lower(COALESCE(name, description)) LIMIT 5000""", p, CatalogoProdutoJdbcAdapter::map);
    }

    @Override
    public Optional<Linha> porId(UUID org, UUID id) {
        return jdbc.query("SELECT " + COLS + " FROM product WHERE organization_id = :org AND id = :id AND deleted_at IS NULL",
                new MapSqlParameterSource("org", org).addValue("id", id), CatalogoProdutoJdbcAdapter::map).stream().findFirst();
    }

    @Override
    public boolean codigoEmUso(UUID org, String codigo, UUID ignorar) {
        Integer n = jdbc.queryForObject("""
                SELECT count(*) FROM product WHERE organization_id = :org AND lower(code) = lower(:c) AND deleted_at IS NULL
                   AND (CAST(:id AS uuid) IS NULL OR id <> :id)""",
                new MapSqlParameterSource("org", org).addValue("c", codigo).addValue("id", ignorar), Integer.class);
        return n != null && n > 0;
    }

    @Override
    public void inserir(UUID org, UUID id, Chaves c, String dados, UUID usuario) {
        jdbc.update("""
                INSERT INTO product (id, organization_id, code, name, description, ncm, hs_code, commodity_type, scientific_name,
                       origin_country, unit, standard_price, currency, status, ai_generated, ai_confidence, dados, version, created_by,
                       created_at, updated_at)
                VALUES (:id, :org, :code, :name, :desc, :ncm, :hs, :com, :sci, :pais, :unit, :preco, :moeda, :status, :ia, :conf,
                        CAST(:dados AS jsonb), 1, :usuario, now(), now())""", p(org, id, c).addValue("dados", dados).addValue("usuario", usuario));
    }

    @Override
    public int atualizar(UUID org, UUID id, long versaoEsperada, Chaves c, String dados) {
        return jdbc.update("""
                UPDATE product SET code = :code, name = :name, description = :desc, ncm = :ncm, hs_code = :hs, commodity_type = :com,
                       scientific_name = :sci, origin_country = :pais, unit = :unit, standard_price = :preco, currency = :moeda,
                       status = :status, ai_generated = :ia, ai_confidence = :conf, dados = CAST(:dados AS jsonb),
                       version = version + 1, updated_at = now()
                 WHERE organization_id = :org AND id = :id AND version = :v AND deleted_at IS NULL""",
                p(org, id, c).addValue("dados", dados).addValue("v", versaoEsperada));
    }

    @Override
    public void registrarVersao(UUID org, UUID produto, long versao, String resumo, String campos, String snapshot, UUID usuario) {
        jdbc.update("""
                INSERT INTO product_version (id, organization_id, product_id, version, resumo, campos, snapshot, modificado_por)
                VALUES (:id, :org, :p, :v, :r, :c, CAST(:s AS jsonb), :u)""", new MapSqlParameterSource("id", UUID.randomUUID())
                .addValue("org", org).addValue("p", produto).addValue("v", versao).addValue("r", resumo).addValue("c", campos)
                .addValue("s", snapshot).addValue("u", usuario));
    }

    @Override
    public List<Versao> versoes(UUID org, UUID produto) {
        return jdbc.query("""
                SELECT version, resumo, campos, modificado_em, modificado_por FROM product_version
                 WHERE organization_id = :org AND product_id = :p ORDER BY version DESC LIMIT 50""",
                new MapSqlParameterSource("org", org).addValue("p", produto), (rs, i) -> new Versao(rs.getLong(1), rs.getString(2),
                        rs.getString(3), rs.getObject(4, OffsetDateTime.class), rs.getObject(5, UUID.class)));
    }

    @Override
    public long usos(UUID org, UUID id) {
        Long n = jdbc.queryForObject("""
                SELECT (SELECT count(*) FROM export_item WHERE organization_id = :org AND product_id = :id)
                     + (SELECT count(*) FROM lote WHERE organization_id = :org AND product_id = :id)""",
                new MapSqlParameterSource("org", org).addValue("id", id), Long.class);
        return n == null ? 0 : n;
    }

    @Override
    public void excluirLogico(UUID org, UUID id) {
        jdbc.update("UPDATE product SET deleted_at = now(), status = 'INACTIVE', updated_at = now() WHERE organization_id = :org AND id = :id",
                new MapSqlParameterSource("org", org).addValue("id", id));
    }

    @Override
    public Map<String, Long> destinosExportados(UUID org, UUID produto) {
        Map<String, Long> m = new LinkedHashMap<>();
        jdbc.query("""
                SELECT e.destination_country, count(*) FROM export_item i JOIN export e ON e.id = i.export_id
                 WHERE i.organization_id = :org AND i.product_id = :p AND e.destination_country IS NOT NULL
                 GROUP BY e.destination_country ORDER BY count(*) DESC LIMIT 5""",
                new MapSqlParameterSource("org", org).addValue("p", produto), rs -> {
                    m.put(rs.getString(1), rs.getLong(2));
                });
        return m;
    }
}
