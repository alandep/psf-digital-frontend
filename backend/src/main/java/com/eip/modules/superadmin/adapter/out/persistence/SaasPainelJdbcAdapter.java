package com.eip.modules.superadmin.adapter.out.persistence;

import com.eip.modules.superadmin.domain.port.out.SaasPainelPort;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Lazy;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Consultas cross-tenant pelo {@code reportingJdbcTemplate} (papel {@code eip_report}, BYPASSRLS e somente SELECT).
 * Os parametros globais ({@code saas_parametro}, sem RLS) usam o datasource principal.
 */
@Component
public class SaasPainelJdbcAdapter implements SaasPainelPort {

    /** Mesma regra de consumo do {@code UsageQuotaService}: descarta a linha duplicada de desfecho. */
    private static final String CONSUMO = """
            (a.outcome IS NULL OR (a.outcome = 'SUCCESS' AND NOT EXISTS (
                SELECT 1 FROM ai_usage_event r WHERE r.organization_id = a.organization_id AND r.request_id = a.request_id
                   AND r.outcome IS NULL AND r.id <> a.id)))""";
    private static final String OCR_OPS = "('OCR_DOCUMENT','DOCUMENT_EXTRACTION')";

    /** Eventos derivados das tabelas de origem + eventos instrumentados ({@code product_event}). */
    private static final String EVENTOS = """
            WITH ev AS (
              SELECT o.id AS org, 'SIGNUP_COMPLETED' AS evento, o.created_at AS quando, o.owner_user_id AS usr,
                     'Cadastro conclu\u00eddo' AS detalhe FROM organization o WHERE o.created_at >= :desde
              UNION ALL
              SELECT s.organization_id, 'ONBOARDING_STARTED', s.created_at, NULL, 'Assinatura iniciada \u2022 ' || s.plan_name
                FROM subscription s WHERE s.created_at >= :desde
              UNION ALL
              SELECT i.organization_id, 'CHECKOUT_COMPLETED', i.paid_at, NULL,
                     'Fatura paga \u2022 ' || COALESCE(i.plan_name, i.description, i.number, '')
                FROM invoice i WHERE i.paid_at >= :desde
              UNION ALL
              SELECT p.organization_id, 'PRODUCT_CREATED', p.created_at, NULL,
                     'Produto ' || COALESCE(p.name, p.description) || COALESCE(' \u2022 NCM ' || p.ncm, '')
                FROM product p WHERE p.created_at >= :desde
              UNION ALL
              SELECT c.organization_id, 'CUSTOMER_CREATED', c.created_at, NULL, 'Cliente ' || c.name || ' criado'
                FROM customer c WHERE c.created_at >= :desde
              UNION ALL
              SELECT e.organization_id, CASE WHEN e.rn = 1 THEN 'FIRST_EXPORT_CREATED' ELSE 'EXPORT_CREATED' END, e.created_at,
                     NULL, 'Exporta\u00e7\u00e3o ' || COALESCE(e.reference, '') || ' criada'
                FROM (SELECT x.*, row_number() OVER (PARTITION BY x.organization_id ORDER BY x.created_at) rn FROM export x) e
               WHERE e.created_at >= :desde
              UNION ALL
              SELECT d.organization_id, 'DOCUMENT_GENERATED', d.created_at, NULL,
                     COALESCE(d.doc_type, 'Documento') || COALESCE(' \u2022 ' || COALESCE(d.title, d.original_filename), '')
                FROM document d WHERE d.created_at >= :desde
              UNION ALL
              SELECT a.organization_id, 'AI_USED', a.created_at, a.user_id,
                     'AI|' || a.operation || '|' || COALESCE(NULLIF(a.total_tokens, 0), a.input_units + a.output_units)
                FROM ai_usage_event a WHERE a.created_at >= :desde AND """ + CONSUMO + """

              UNION ALL
              SELECT pe.organization_id, pe.event, pe.occurred_at, pe.user_id, COALESCE(pe.properties, '')
                FROM product_event pe WHERE pe.occurred_at >= :desde
            )
            """;

    private final NamedParameterJdbcTemplate rep;
    private final JdbcTemplate jdbc;

    public SaasPainelJdbcAdapter(@Lazy @Qualifier("reportingJdbcTemplate") JdbcTemplate reportingJdbc, JdbcTemplate jdbc) {
        this.rep = new NamedParameterJdbcTemplate(reportingJdbc);
        this.jdbc = jdbc;
    }

    @Override
    public List<Tenant> tenants() {
        return rep.query("""
                SELECT o.id, o.name, le.cnpj, s.plan_code, s.plan_name, s.status, s.amount, s.coupon_price,
                       s.coupon_cycles_remaining, s.billing_interval, s.trial_end, s.next_due_date, s.asaas_subscription_id,
                       (SELECT count(*) FROM organization_membership m WHERE m.organization_id = o.id
                           AND m.status IN ('ACTIVE','PENDING')) AS usuarios
                  FROM organization o
                  LEFT JOIN LATERAL (SELECT cnpj FROM legal_entity l WHERE l.organization_id = o.id
                                      ORDER BY l.created_at LIMIT 1) le ON true
                  LEFT JOIN LATERAL (SELECT * FROM subscription x WHERE x.organization_id = o.id
                                      ORDER BY x.created_at DESC LIMIT 1) s ON true
                 ORDER BY o.name""", new MapSqlParameterSource(), (rs, i) -> {
            String asaas = rs.getString("asaas_subscription_id");
            return new Tenant(rs.getObject("id", UUID.class), rs.getString("name"), rs.getString("cnpj"),
                    rs.getString("plan_code"), rs.getString("plan_name"), rs.getString("status"), rs.getBigDecimal("amount"),
                    rs.getBigDecimal("coupon_price"), (Integer) rs.getObject("coupon_cycles_remaining"),
                    rs.getString("billing_interval"), rs.getObject("trial_end", OffsetDateTime.class),
                    rs.getObject("next_due_date", LocalDate.class), asaas != null && !asaas.isBlank(), rs.getLong("usuarios"));
        });
    }

    @Override
    public List<CustoIa> custosIa(OffsetDateTime desde) {
        return rep.query("SELECT a.organization_id, COALESCE(SUM(a.provider_cost) FILTER (WHERE a.operation NOT IN " + OCR_OPS
                + "), 0) AS ia, COALESCE(SUM(a.provider_cost) FILTER (WHERE a.operation IN " + OCR_OPS + "), 0) AS ocr "
                + "FROM ai_usage_event a WHERE a.created_at >= :desde AND " + CONSUMO + " GROUP BY a.organization_id",
                new MapSqlParameterSource("desde", desde), (rs, i) -> new CustoIa(rs.getObject(1, UUID.class),
                        rs.getBigDecimal("ia"), rs.getBigDecimal("ocr")));
    }

    @Override
    public Financeiro financeiro(OffsetDateTime desde) {
        var p = new MapSqlParameterSource("desde", desde);
        return rep.queryForObject("""
                SELECT COALESCE(SUM(amount) FILTER (WHERE paid_at >= :desde), 0) AS bruta,
                       COALESCE(SUM(amount - net_value) FILTER (WHERE paid_at >= :desde AND net_value IS NOT NULL), 0) AS taxas,
                       count(*) FILTER (WHERE status IN ('FAILED','OVERDUE')
                                          AND COALESCE(due_date, issued_at::date) >= CAST(:desde AS date)) AS falhas
                  FROM invoice""", p, (rs, i) -> new Financeiro(rs.getBigDecimal("bruta"), rs.getBigDecimal("taxas"),
                rs.getLong("falhas")));
    }

    @Override
    public long empresasComExportacao(OffsetDateTime de, OffsetDateTime ate) {
        Long n = rep.queryForObject("SELECT count(DISTINCT organization_id) FROM export WHERE created_at >= :de AND created_at < :ate",
                new MapSqlParameterSource("de", de).addValue("ate", ate), Long.class);
        return n == null ? 0 : n;
    }

    @Override
    public long cancelamentos(OffsetDateTime desde) {
        Long n = rep.queryForObject("SELECT count(DISTINCT organization_id) FROM subscription WHERE canceled_at >= :desde",
                new MapSqlParameterSource("desde", desde), Long.class);
        return n == null ? 0 : n;
    }

    @Override
    public Funil funil(OffsetDateTime desde) {
        return rep.queryForObject("""
                WITH novas AS (SELECT id FROM organization WHERE created_at >= :desde)
                SELECT (SELECT count(*) FROM demo_request WHERE created_at >= :desde) AS demos,
                       (SELECT count(*) FROM novas) AS cadastros,
                       (SELECT count(*) FROM novas n WHERE EXISTS (SELECT 1 FROM subscription s WHERE s.organization_id = n.id)) AS trials,
                       (SELECT count(*) FROM novas n WHERE EXISTS (SELECT 1 FROM invoice i WHERE i.organization_id = n.id
                           AND i.paid_at IS NOT NULL)) AS pagantes,
                       (SELECT count(*) FROM novas n WHERE EXISTS (SELECT 1 FROM product p WHERE p.organization_id = n.id)
                           OR EXISTS (SELECT 1 FROM customer c WHERE c.organization_id = n.id)) AS ativados,
                       (SELECT count(*) FROM novas n WHERE EXISTS (SELECT 1 FROM export e WHERE e.organization_id = n.id)) AS exportou
                """, new MapSqlParameterSource("desde", desde), (rs, i) -> new Funil(rs.getLong("demos"), rs.getLong("cadastros"),
                rs.getLong("trials"), rs.getLong("pagantes"), rs.getLong("ativados"), rs.getLong("exportou")));
    }

    @Override
    public Map<String, BigDecimal> parametros() {
        Map<String, BigDecimal> m = new LinkedHashMap<>();
        jdbc.query("SELECT chave, valor FROM saas_parametro ORDER BY chave", rs -> {
            m.put(rs.getString(1), rs.getBigDecimal(2));
        });
        return m;
    }

    @Override
    public void salvarParametros(Map<String, BigDecimal> valores, UUID usuario) {
        valores.forEach((k, v) -> jdbc.update("""
                INSERT INTO saas_parametro (chave, valor, atualizado_em, atualizado_por) VALUES (?, ?, now(), ?)
                ON CONFLICT (chave) DO UPDATE SET valor = EXCLUDED.valor, atualizado_em = now(),
                       atualizado_por = EXCLUDED.atualizado_por""", k, v, usuario));
    }

    @Override
    public List<Evento> eventos(OffsetDateTime desde, String tipo, String q, int limite) {
        var p = new MapSqlParameterSource("desde", desde).addValue("limite", limite).addValue("tipo", tipo)
                .addValue("q", q == null ? null : "%" + q.toLowerCase(java.util.Locale.ROOT) + "%");
        return rep.query(EVENTOS + """
                SELECT ev.quando, ev.org, o.name AS empresa, ev.evento, ev.detalhe, u.email
                  FROM ev LEFT JOIN organization o ON o.id = ev.org LEFT JOIN app_user u ON u.id = ev.usr
                 WHERE ev.quando IS NOT NULL AND (CAST(:tipo AS text) IS NULL OR ev.evento = :tipo)
                   AND (CAST(:q AS text) IS NULL OR lower(COALESCE(o.name, '') || ' ' || COALESCE(u.email, '') || ' '
                        || COALESCE(ev.detalhe, '')) LIKE :q)
                 ORDER BY ev.quando DESC LIMIT :limite""", p, (rs, i) -> new Evento(rs.getObject("quando", OffsetDateTime.class),
                rs.getObject("org", UUID.class), rs.getString("empresa"), rs.getString("evento"), rs.getString("detalhe"),
                rs.getString("email")));
    }

    @Override
    public Map<String, Long> contagemEventos(OffsetDateTime desde) {
        Map<String, Long> m = new HashMap<>();
        rep.query(EVENTOS + "SELECT evento, count(*) FROM ev GROUP BY evento", new MapSqlParameterSource("desde", desde),
                rs -> {
                    m.put(rs.getString(1), rs.getLong(2));
                });
        return m;
    }

    @Override
    public long tenantsComEventos(OffsetDateTime desde) {
        Long n = rep.queryForObject(EVENTOS + "SELECT count(DISTINCT org) FROM ev", new MapSqlParameterSource("desde", desde),
                Long.class);
        return n == null ? 0 : n;
    }
}
