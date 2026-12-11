package com.eip.modules.superadmin.adapter.out.persistence;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Lazy;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import com.eip.modules.superadmin.domain.port.out.ConvitesPort;

/**
 * {@code trial_invitation} (tabela da plataforma, sem RLS) pelo papel da aplicação. Os indicadores de uso do
 * Tenant vêm do {@code reportingJdbcTemplate} (papel {@code eip_report}, somente SELECT, ignora RLS), e o último
 * acesso de {@code app_user} (tabela de identidade, sem RLS).
 */
@Component
class ConvitesJdbcAdapter implements ConvitesPort {

    private static final String COLS = "id, nome, email, telefone, empresa, pais, cnpj, tax_id_type, tax_id, segmento,"
            + " dias_teste, modulos, limite_ia, limite_ocr, dados_demo, observacoes, status, token_hash, token_expira_em,"
            + " enviado_em, envios, ativado_em, trial_fim, organization_id, user_id, lead_id, revogado_em,"
            + " motivo_revogacao, convertido_em, pendencia, created_at, updated_at, version";

    private final JdbcTemplate jdbc;
    private final JdbcTemplate rep;

    ConvitesJdbcAdapter(JdbcTemplate jdbc, @Lazy @Qualifier("reportingJdbcTemplate") JdbcTemplate reportingJdbc) {
        this.jdbc = jdbc;
        this.rep = reportingJdbc;
    }

    @Override
    public List<Convite> listar() {
        return jdbc.query("SELECT " + COLS + " FROM trial_invitation ORDER BY created_at DESC LIMIT 1000", this::map);
    }

    @Override
    public Optional<Convite> porId(UUID id) {
        return jdbc.query("SELECT " + COLS + " FROM trial_invitation WHERE id = ?", this::map, id).stream().findFirst();
    }

    @Override
    public Optional<Convite> porTokenHash(String tokenHash) {
        return jdbc.query("SELECT " + COLS + " FROM trial_invitation WHERE token_hash = ?", this::map, tokenHash)
                .stream().findFirst();
    }

    @Override
    public boolean existeAbertoPorEmail(String email, UUID exceto) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM trial_invitation WHERE lower(email) = lower(?)"
                + " AND status IN ('RASCUNHO','PENDENTE') AND (?::uuid IS NULL OR id <> ?::uuid)", Integer.class,
                email, exceto, exceto);
        return n != null && n > 0;
    }

    @Override
    public boolean emailComConta(String email) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM app_user WHERE lower(email) = lower(?)", Integer.class,
                email);
        return n != null && n > 0;
    }

    @Override
    public void inserir(Convite c, UUID usuario) {
        jdbc.update("INSERT INTO trial_invitation (id, nome, email, telefone, empresa, pais, cnpj, tax_id_type, tax_id,"
                + " segmento, dias_teste, modulos, limite_ia, limite_ocr, dados_demo, observacoes, status, lead_id,"
                + " created_by, created_at, updated_at) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                c.id(), c.nome(), c.email(), c.telefone(), c.empresa(), c.pais(), c.cnpj(), c.taxIdType(), c.taxId(),
                c.segmento(), c.diasTeste(), String.join(",", c.modulos()), c.limiteIa(), c.limiteOcr(), c.dadosDemo(),
                c.observacoes(), c.status(), c.leadId(), usuario, c.criadoEm(), c.atualizadoEm());
    }

    @Override
    public boolean atualizar(Convite c, long versaoEsperada) {
        return jdbc.update("UPDATE trial_invitation SET nome = ?, email = ?, telefone = ?, empresa = ?, pais = ?,"
                + " cnpj = ?, tax_id_type = ?, tax_id = ?, segmento = ?, dias_teste = ?, modulos = ?, limite_ia = ?,"
                + " limite_ocr = ?, dados_demo = ?, observacoes = ?, status = ?, token_hash = ?, token_expira_em = ?,"
                + " enviado_em = ?, envios = ?, ativado_em = ?, trial_fim = ?, organization_id = ?, user_id = ?,"
                + " lead_id = ?, revogado_em = ?, motivo_revogacao = ?, convertido_em = ?, pendencia = ?,"
                + " updated_at = now(), version = version + 1 WHERE id = ? AND version = ?",
                c.nome(), c.email(), c.telefone(), c.empresa(), c.pais(), c.cnpj(), c.taxIdType(), c.taxId(),
                c.segmento(), c.diasTeste(), String.join(",", c.modulos()), c.limiteIa(), c.limiteOcr(), c.dadosDemo(),
                c.observacoes(), c.status(), c.tokenHash(), c.tokenExpiraEm(), c.enviadoEm(), c.envios(),
                c.ativadoEm(), c.trialFim(), c.organizationId(), c.userId(), c.leadId(), c.revogadoEm(),
                c.motivoRevogacao(), c.convertidoEm(), c.pendencia(), c.id(), versaoEsperada) == 1;
    }

    @Override
    public void evento(UUID conviteId, String tipo, String detalhe, UUID usuario) {
        jdbc.update("INSERT INTO trial_invitation_event (id, invitation_id, tipo, detalhe, user_id) VALUES (?,?,?,?,?)",
                UUID.randomUUID(), conviteId, tipo, detalhe == null || detalhe.length() <= 2000 ? detalhe
                        : detalhe.substring(0, 2000), usuario);
    }

    @Override
    public List<Evento> eventos(UUID conviteId) {
        return jdbc.query("SELECT e.id, e.tipo, e.detalhe, e.created_at, u.name FROM trial_invitation_event e"
                + " LEFT JOIN app_user u ON u.id = e.user_id WHERE e.invitation_id = ? ORDER BY e.created_at DESC",
                (rs, i) -> new Evento(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3),
                        rs.getObject(4, OffsetDateTime.class), rs.getString(5)), conviteId);
    }

    @Override
    public Optional<Uso> uso(UUID organizationId, UUID userId) {
        var acesso = jdbc.query("SELECT last_login_at, login_count FROM app_user WHERE id = ?",
                (rs, i) -> new Object[] {rs.getObject(1, OffsetDateTime.class), rs.getInt(2)}, userId);
        var ev = rep.query("SELECT count(*), count(*) FILTER (WHERE event IN ('EXPORT_CREATED','FIRST_EXPORT_CREATED'))"
                + " FROM product_event WHERE organization_id = ?",
                (rs, i) -> new long[] {rs.getLong(1), rs.getLong(2)}, organizationId);
        var ia = rep.query("SELECT count(*), coalesce(sum(ocr_pages), 0) FROM ai_usage_event WHERE organization_id = ?",
                (rs, i) -> new long[] {rs.getLong(1), rs.getLong(2)}, organizationId);
        var sub = rep.query("SELECT status, trial_end, asaas_subscription_id FROM subscription WHERE organization_id = ?"
                + " ORDER BY created_at DESC LIMIT 1", (rs, i) -> new Object[] {rs.getString(1),
                        rs.getObject(2, OffsetDateTime.class), rs.getString(3)}, organizationId);
        Object[] a = acesso.isEmpty() ? new Object[] {null, 0} : acesso.get(0);
        long[] e = ev.isEmpty() ? new long[] {0, 0} : ev.get(0);
        long[] g = ia.isEmpty() ? new long[] {0, 0} : ia.get(0);
        Object[] s = sub.isEmpty() ? new Object[] {null, null, null} : sub.get(0);
        String status = (String) s[0];
        boolean pagante = status != null && Set.of("ACTIVE", "PAST_DUE", "GRACE_PERIOD").contains(status)
                && s[2] != null && !((String) s[2]).isBlank();
        return Optional.of(new Uso((OffsetDateTime) a[0], (Integer) a[1], e[0], e[1], g[0], g[1], status,
                (OffsetDateTime) s[1], pagante));
    }

    private Convite map(ResultSet rs, int i) throws SQLException {
        String mods = rs.getString("modulos");
        Set<String> modulos = mods == null || mods.isBlank() ? Set.of()
                : Arrays.stream(mods.split(",")).map(String::trim).filter(x -> !x.isEmpty())
                        .collect(Collectors.toCollection(LinkedHashSet::new));
        return new Convite(rs.getObject("id", UUID.class), rs.getString("nome"), rs.getString("email"),
                rs.getString("telefone"), rs.getString("empresa"), rs.getString("pais"), rs.getString("cnpj"),
                rs.getString("tax_id_type"), rs.getString("tax_id"), rs.getString("segmento"), rs.getInt("dias_teste"),
                modulos, rs.getObject("limite_ia", BigDecimal.class), rs.getObject("limite_ocr", BigDecimal.class),
                rs.getBoolean("dados_demo"), rs.getString("observacoes"), rs.getString("status"),
                rs.getString("token_hash"), rs.getObject("token_expira_em", OffsetDateTime.class),
                rs.getObject("enviado_em", OffsetDateTime.class), rs.getInt("envios"),
                rs.getObject("ativado_em", OffsetDateTime.class), rs.getObject("trial_fim", OffsetDateTime.class),
                rs.getObject("organization_id", UUID.class), rs.getObject("user_id", UUID.class),
                rs.getObject("lead_id", UUID.class), rs.getObject("revogado_em", OffsetDateTime.class),
                rs.getString("motivo_revogacao"), rs.getObject("convertido_em", OffsetDateTime.class),
                rs.getString("pendencia"), rs.getObject("created_at", OffsetDateTime.class),
                rs.getObject("updated_at", OffsetDateTime.class), rs.getLong("version"));
    }
}
