package com.eip.modules.superadmin.adapter.out.persistence;

import com.eip.modules.superadmin.domain.port.out.SaasLeadsPort;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Lazy;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * {@code saas_lead} e {@code demo_request} sao globais (datasource principal). A situacao dos Tenants (assinatura e
 * faturas, com RLS) e lida pelo {@code reportingJdbcTemplate} (papel {@code eip_report}, somente SELECT).
 */
@Component
public class SaasLeadsJdbcAdapter implements SaasLeadsPort {

    private static final String COLS = """
            id, nome, empresa, email, telefone, cnpj, canal, origem, campanha, mensagem, status, motivo_perda, notas,
            organization_id, trial_em, cliente_em, created_at, updated_at""";

    private final NamedParameterJdbcTemplate jdbc;
    private final NamedParameterJdbcTemplate rep;

    public SaasLeadsJdbcAdapter(JdbcTemplate jdbc, @Lazy @Qualifier("reportingJdbcTemplate") JdbcTemplate reportingJdbc) {
        this.jdbc = new NamedParameterJdbcTemplate(jdbc);
        this.rep = new NamedParameterJdbcTemplate(reportingJdbc);
    }

    private static Lead map(ResultSet rs, int i) throws SQLException {
        return new Lead(rs.getObject("id", UUID.class), rs.getString("nome"), rs.getString("empresa"), rs.getString("email"),
                rs.getString("telefone"), rs.getString("cnpj"), rs.getString("canal"), rs.getString("origem"),
                rs.getString("campanha"), rs.getString("mensagem"), rs.getString("status"), rs.getString("motivo_perda"),
                rs.getString("notas"), rs.getObject("organization_id", UUID.class), rs.getObject("trial_em", OffsetDateTime.class),
                rs.getObject("cliente_em", OffsetDateTime.class), rs.getObject("created_at", OffsetDateTime.class),
                rs.getObject("updated_at", OffsetDateTime.class));
    }

    @Override
    public List<Lead> listar(Filtro f, int limite) {
        var p = new MapSqlParameterSource("limite", limite).addValue("status", f.status()).addValue("canal", f.canal())
                .addValue("origem", f.origem()).addValue("desde", f.desde())
                .addValue("q", f.q() == null ? null : "%" + f.q().toLowerCase(Locale.ROOT) + "%");
        return jdbc.query("SELECT " + COLS + """
                 FROM saas_lead
                 WHERE (CAST(:status AS text) IS NULL OR status = :status)
                   AND (CAST(:canal AS text) IS NULL OR canal = :canal)
                   AND (CAST(:origem AS text) IS NULL OR origem = :origem)
                   AND (CAST(:desde AS timestamptz) IS NULL OR created_at >= :desde)
                   AND (CAST(:q AS text) IS NULL OR lower(nome || ' ' || COALESCE(empresa, '') || ' ' || email) LIKE :q)
                 ORDER BY created_at DESC LIMIT :limite""", p, SaasLeadsJdbcAdapter::map);
    }

    @Override
    public Optional<Lead> porId(UUID id) {
        return jdbc.query("SELECT " + COLS + " FROM saas_lead WHERE id = :id", new MapSqlParameterSource("id", id),
                SaasLeadsJdbcAdapter::map).stream().findFirst();
    }

    @Override
    public Optional<Lead> porEmail(String email) {
        return jdbc.query("SELECT " + COLS + " FROM saas_lead WHERE lower(email) = lower(:e)", new MapSqlParameterSource("e", email),
                SaasLeadsJdbcAdapter::map).stream().findFirst();
    }

    @Override
    public UUID inserir(Novo n, UUID usuario) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO saas_lead (id, nome, empresa, email, telefone, cnpj, canal, origem, campanha, mensagem, status,
                       organization_id, trial_em, cliente_em, created_at, updated_at, updated_by)
                VALUES (:id, :nome, :empresa, :email, :telefone, :cnpj, :canal, :origem, :campanha, :mensagem, :status, :org,
                        :trial, :cliente, COALESCE(CAST(:criado AS timestamptz), now()), now(), :usuario)
                ON CONFLICT (lower(email)) DO NOTHING""", new MapSqlParameterSource("id", id).addValue("nome", n.nome())
                .addValue("empresa", n.empresa()).addValue("email", n.email()).addValue("telefone", n.telefone())
                .addValue("cnpj", n.cnpj()).addValue("canal", n.canal()).addValue("origem", n.origem())
                .addValue("campanha", n.campanha()).addValue("mensagem", n.mensagem()).addValue("status", n.status())
                .addValue("org", n.organizationId()).addValue("trial", n.trialEm()).addValue("cliente", n.clienteEm())
                .addValue("criado", n.criadoEm()).addValue("usuario", usuario));
        return id;
    }

    @Override
    public void atualizarDados(UUID id, String nome, String empresa, String telefone, String cnpj, String canal, String origem,
            String notas, UUID usuario) {
        jdbc.update("""
                UPDATE saas_lead SET nome = :nome, empresa = :empresa, telefone = :telefone, cnpj = :cnpj, canal = :canal,
                       origem = :origem, notas = :notas, updated_at = now(), updated_by = :usuario WHERE id = :id""",
                new MapSqlParameterSource("id", id).addValue("nome", nome).addValue("empresa", empresa)
                        .addValue("telefone", telefone).addValue("cnpj", cnpj).addValue("canal", canal).addValue("origem", origem)
                        .addValue("notas", notas).addValue("usuario", usuario));
    }

    @Override
    public void atualizarStatus(UUID id, String status, String motivoPerda, UUID usuario) {
        jdbc.update("""
                UPDATE saas_lead SET status = :status, motivo_perda = :motivo, updated_at = now(), updated_by = :usuario
                 WHERE id = :id""", new MapSqlParameterSource("id", id).addValue("status", status).addValue("motivo", motivoPerda)
                .addValue("usuario", usuario));
    }

    @Override
    public int importarDemonstracoes() {
        return jdbc.update("""
                INSERT INTO saas_lead (id, nome, empresa, email, telefone, cnpj, canal, origem, campanha, mensagem, status,
                       demo_request_id, created_at, updated_at)
                SELECT gen_random_uuid(), d.name, d.company, lower(d.email), d.phone, d.cnpj,
                       CASE d.origin WHEN 'PRECOS_ENTERPRISE' THEN 'PRICING' ELSE 'DEMO' END,
                       COALESCE(NULLIF(d.utm_source, ''), 'DIRECT'), d.utm_campaign, d.message, 'NEW', d.id, d.created_at, now()
                  FROM (SELECT DISTINCT ON (lower(email)) * FROM demo_request ORDER BY lower(email), created_at) d
                 WHERE NOT EXISTS (SELECT 1 FROM saas_lead l WHERE lower(l.email) = lower(d.email))
                ON CONFLICT (lower(email)) DO NOTHING""", new MapSqlParameterSource());
    }

    @Override
    public List<Tenant> tenants() {
        return rep.query("""
                SELECT o.id, o.name, o.created_at, u.email, u.name AS dono, u.phone,
                       (SELECT cnpj FROM legal_entity l WHERE l.organization_id = o.id ORDER BY l.created_at LIMIT 1) AS cnpj,
                       (SELECT min(s.created_at) FROM subscription s WHERE s.organization_id = o.id) AS trial_em,
                       (SELECT min(i.paid_at) FROM invoice i WHERE i.organization_id = o.id AND i.paid_at IS NOT NULL) AS cliente_em,
                       (SELECT s.status FROM subscription s WHERE s.organization_id = o.id ORDER BY s.created_at DESC LIMIT 1) AS st
                  FROM organization o LEFT JOIN app_user u ON u.id = o.owner_user_id""", new MapSqlParameterSource(),
                (rs, i) -> new Tenant(rs.getObject("id", UUID.class), rs.getString("name"), rs.getString("email"),
                        rs.getString("dono"), rs.getString("phone"), rs.getString("cnpj"),
                        rs.getObject("created_at", OffsetDateTime.class), rs.getObject("trial_em", OffsetDateTime.class),
                        rs.getObject("cliente_em", OffsetDateTime.class), rs.getString("st")));
    }

    @Override
    public void sincronizar(UUID id, UUID orgId, OffsetDateTime trialEm, OffsetDateTime clienteEm, String status) {
        jdbc.update("""
                UPDATE saas_lead SET organization_id = COALESCE(organization_id, :org), trial_em = COALESCE(trial_em, :trial),
                       cliente_em = COALESCE(cliente_em, CAST(:cliente AS timestamptz)),
                       status = COALESCE(CAST(:status AS text), status),
                       updated_at = CASE WHEN CAST(:status AS text) IS NOT NULL AND CAST(:status AS text) <> status
                                         THEN now() ELSE updated_at END
                 WHERE id = :id""", new MapSqlParameterSource("id", id).addValue("org", orgId).addValue("trial", trialEm)
                .addValue("cliente", clienteEm).addValue("status", status));
    }
}
