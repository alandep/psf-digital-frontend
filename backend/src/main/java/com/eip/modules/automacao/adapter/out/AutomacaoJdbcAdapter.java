package com.eip.modules.automacao.adapter.out;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import com.eip.modules.automacao.domain.AutomacaoPort;

/**
 * Adapter JDBC das automacoes e dos fatos do EIP. Cada fato e uma consulta fixa e parametrizada (o codigo do fato
 * escolhe a consulta, nunca entra no SQL). Tabelas de negocio filtradas pelo Tenant, alem da RLS.
 */
@Repository
class AutomacaoJdbcAdapter implements AutomacaoPort {

    private static final int MAX_ALVOS = 500;
    private static final String SELECT = "SELECT r.id, r.nome, r.descricao, r.categoria, r.prioridade, r.gatilho::text AS g,"
            + " r.condicao::text AS c, r.acoes::text AS a, r.status, r.falhas_consecutivas, r.webhook_token_hash,"
            + " r.ultima_execucao, r.total_execucoes, r.total_sucessos, r.version, u.name AS criado_por, r.created_at,"
            + " r.updated_at, ag.proxima_execucao FROM automacao_regra r LEFT JOIN app_user u ON u.id = r.created_by"
            + " LEFT JOIN automacao_agenda ag ON ag.regra_id = r.id WHERE r.organization_id = ?";
    private static final String SELECT_EXEC = "SELECT x.id, x.regra_id, r.nome, r.categoria, r.gatilho->>'tipo' AS gatilho,"
            + " x.origem, x.status, x.iniciado_em, x.duracao_ms, x.entidades, x.resultado, x.erro FROM automacao_execucao x"
            + " JOIN automacao_regra r ON r.id = x.regra_id WHERE x.organization_id = ?"
            + " AND (?::uuid IS NULL OR x.regra_id = ?::uuid) AND (?::text IS NULL OR x.status = ?)"
            + " AND (?::timestamptz IS NULL OR x.iniciado_em >= ?)";

    private final JdbcTemplate jdbc;

    AutomacaoJdbcAdapter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<Regra> listar(UUID org) {
        return jdbc.query(SELECT + " ORDER BY r.created_at DESC, r.id", (rs, i) -> regra(rs), org);
    }

    @Override
    public Optional<Regra> porId(UUID org, UUID id) {
        return jdbc.query(SELECT + " AND r.id = ?", (rs, i) -> regra(rs), org, id).stream().findFirst();
    }

    @Override
    public boolean nomeExiste(UUID org, String nome, UUID excetoId) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM automacao_regra WHERE organization_id = ?"
                + " AND lower(btrim(nome)) = lower(btrim(?)) AND (?::uuid IS NULL OR id <> ?::uuid)", Integer.class,
                org, nome, excetoId, excetoId);
        return n != null && n > 0;
    }

    @Override
    public void inserir(UUID org, UUID id, Gravacao g, UUID usuario) {
        jdbc.update("INSERT INTO automacao_regra (id, organization_id, nome, descricao, categoria, prioridade, gatilho,"
                + " condicao, acoes, status, version, created_by, created_at, updated_at)"
                + " VALUES (?, ?, ?, ?, ?, ?, ?::jsonb, ?::jsonb, ?::jsonb, ?, 0, ?, now(), now())",
                id, org, g.nome(), g.descricao(), g.categoria(), g.prioridade(), g.gatilhoJson(), g.condicaoJson(),
                g.acoesJson(), g.status(), usuario);
    }

    @Override
    public boolean atualizar(UUID org, UUID id, Gravacao g, long versao) {
        return jdbc.update("UPDATE automacao_regra SET nome = ?, descricao = ?, categoria = ?, prioridade = ?,"
                + " gatilho = ?::jsonb, condicao = ?::jsonb, acoes = ?::jsonb, status = ?, falhas_consecutivas = 0,"
                + " version = version + 1, updated_at = now() WHERE organization_id = ? AND id = ? AND version = ?",
                g.nome(), g.descricao(), g.categoria(), g.prioridade(), g.gatilhoJson(), g.condicaoJson(),
                g.acoesJson(), g.status(), org, id, versao) == 1;
    }

    @Override
    public boolean definirStatus(UUID org, UUID id, String status) {
        return jdbc.update("UPDATE automacao_regra SET status = ?, falhas_consecutivas = CASE WHEN ? = 'ATIVA' THEN 0"
                + " ELSE falhas_consecutivas END, version = version + 1, updated_at = now()"
                + " WHERE organization_id = ? AND id = ?", status, status, org, id) == 1;
    }

    @Override
    public void definirWebhookToken(UUID org, UUID id, String hash) {
        jdbc.update("UPDATE automacao_regra SET webhook_token_hash = ? WHERE organization_id = ? AND id = ?", hash, org, id);
    }

    @Override
    public boolean remover(UUID org, UUID id) {
        return jdbc.update("DELETE FROM automacao_regra WHERE organization_id = ? AND id = ?", org, id) == 1;
    }

    @Override
    public void registrarResultado(UUID org, UUID id, boolean sucesso, Instant quando, int limiteFalhas) {
        jdbc.update("UPDATE automacao_regra SET ultima_execucao = ?, total_execucoes = total_execucoes + 1,"
                + " total_sucessos = total_sucessos + CASE WHEN ? THEN 1 ELSE 0 END,"
                + " falhas_consecutivas = CASE WHEN ? THEN 0 ELSE falhas_consecutivas + 1 END,"
                + " status = CASE WHEN NOT ? AND falhas_consecutivas + 1 >= ? AND status = 'ATIVA' THEN 'ERRO' ELSE status END"
                + " WHERE organization_id = ? AND id = ?",
                Timestamp.from(quando), sucesso, sucesso, sucesso, limiteFalhas, org, id);
    }

    @Override
    public UUID inserirExecucao(UUID org, NovaExecucao e) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO automacao_execucao (id, organization_id, regra_id, origem, status, iniciado_em, duracao_ms,"
                + " entidades, resultado, erro, detalhes) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, COALESCE(?::jsonb, '{}'::jsonb))",
                id, org, e.regraId(), e.origem(), e.status(), Timestamp.from(e.iniciadoEm()), e.duracaoMs(), e.entidades(),
                e.resultado(), e.erro(), e.detalhesJson());
        return id;
    }

    @Override
    public List<Execucao> execucoes(UUID org, UUID regraId, String status, Instant desde, int offset, int limite) {
        Timestamp d = desde == null ? null : Timestamp.from(desde);
        return jdbc.query(SELECT_EXEC + " ORDER BY x.iniciado_em DESC, x.id OFFSET ? LIMIT ?",
                (rs, i) -> new Execucao(rs.getObject("id", UUID.class), rs.getObject("regra_id", UUID.class),
                        rs.getString("nome"), rs.getString("categoria"), rs.getString("gatilho"), rs.getString("origem"),
                        rs.getString("status"), rs.getTimestamp("iniciado_em").toInstant(), rs.getLong("duracao_ms"),
                        rs.getInt("entidades"), rs.getString("resultado"), rs.getString("erro")),
                org, regraId, regraId, status, status, d, d, offset, limite);
    }

    @Override
    public long contarExecucoes(UUID org, UUID regraId, String status, Instant desde) {
        Timestamp d = desde == null ? null : Timestamp.from(desde);
        Long n = jdbc.queryForObject("SELECT count(*) FROM (" + SELECT_EXEC + ") q", Long.class,
                org, regraId, regraId, status, status, d, d);
        return n == null ? 0 : n;
    }

    @Override
    public Map<String, Number> estatisticas(UUID org, Instant desde) {
        Timestamp d = desde == null ? null : Timestamp.from(desde);
        Map<String, Number> m = new LinkedHashMap<>();
        jdbc.query("SELECT count(*), count(*) FILTER (WHERE status IN ('SUCESSO', 'SEM_ALVOS')),"
                + " count(*) FILTER (WHERE status IN ('FALHA', 'TIMEOUT')), count(*) FILTER (WHERE status = 'PARCIAL'),"
                + " COALESCE(avg(duracao_ms), 0) FROM automacao_execucao WHERE organization_id = ?"
                + " AND (?::timestamptz IS NULL OR iniciado_em >= ?)", rs -> {
                    m.put("total", rs.getLong(1));
                    m.put("sucessos", rs.getLong(2));
                    m.put("falhas", rs.getLong(3));
                    m.put("parciais", rs.getLong(4));
                    m.put("duracaoMedia", rs.getDouble(5));
                }, org, d, d);
        return m;
    }

    @Override
    public List<Alvo> novosAlvos(UUID org, UUID regraId, List<Alvo> alvos) {
        List<Alvo> out = new ArrayList<>();
        for (Alvo a : alvos) {
            int n = jdbc.update("INSERT INTO automacao_alvo (organization_id, regra_id, entidade_chave, disparado_em)"
                    + " VALUES (?, ?, ?, now()) ON CONFLICT DO NOTHING", org, regraId, a.chave());
            if (n == 1) {
                out.add(a);
            }
        }
        return out;
    }

    @Override
    public void agendar(UUID org, UUID regraId, Instant proxima) {
        jdbc.update("INSERT INTO automacao_agenda (regra_id, organization_id, proxima_execucao) VALUES (?, ?, ?)"
                + " ON CONFLICT (regra_id) DO UPDATE SET proxima_execucao = EXCLUDED.proxima_execucao",
                regraId, org, Timestamp.from(proxima));
    }

    @Override
    public void desagendar(UUID regraId) {
        jdbc.update("DELETE FROM automacao_agenda WHERE regra_id = ?", regraId);
    }

    @Override
    public List<Agendada> vencidas(Instant agora, int limite) {
        return jdbc.query("SELECT regra_id, organization_id, proxima_execucao FROM automacao_agenda"
                + " WHERE proxima_execucao <= ? ORDER BY proxima_execucao LIMIT ?",
                (rs, i) -> new Agendada(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class),
                        rs.getTimestamp(3).toInstant()), Timestamp.from(agora), limite);
    }

    @Override
    public boolean reservar(UUID regraId, Instant esperado, Instant lease) {
        return jdbc.update("UPDATE automacao_agenda SET proxima_execucao = ? WHERE regra_id = ? AND proxima_execucao = ?",
                Timestamp.from(lease), regraId, Timestamp.from(esperado)) == 1;
    }

    @Override
    public Optional<UUID> organizacaoDaRegra(UUID regraId) {
        return jdbc.query("SELECT organization_id FROM automacao_agenda WHERE regra_id = ?",
                (rs, i) -> rs.getObject(1, UUID.class), regraId).stream().findFirst();
    }

    // ------------------------------------------------------------ fatos

    @Override
    public List<Alvo> avaliar(UUID org, String fato, Map<String, Integer> p, LocalDate hoje) {
        int dias = p.getOrDefault("dias", 0);
        String lim = " LIMIT " + MAX_ALVOS;
        return switch (fato) {
            case "CERTIFICADO_VENCENDO" -> jdbc.query("SELECT 'CERT:' || id || ':' || expiry_date, tipo || ' ' || certificate_number,"
                    + " 'Vence em ' || to_char(expiry_date, 'DD/MM/YYYY') FROM export_certificate WHERE organization_id = ?"
                    + " AND status IN ('EMITIDO', 'VALIDO', 'VINCULADO') AND expiry_date BETWEEN ? AND ? ORDER BY expiry_date" + lim,
                    (rs, i) -> alvo(rs), org, hoje, hoje.plusDays(dias));
            case "LICENCA_VENCENDO" -> jdbc.query("SELECT 'LIC:' || id || ':' || valida_ate, COALESCE(numero_oficial, numero, id::text),"
                    + " 'Vence em ' || to_char(valida_ate, 'DD/MM/YYYY') FROM licenca WHERE organization_id = ? AND status = 'ATIVA'"
                    + " AND valida_ate BETWEEN ? AND ? ORDER BY valida_ate" + lim, (rs, i) -> alvo(rs), org, hoje, hoje.plusDays(dias));
            case "EMBARQUE_ATRASADO" -> jdbc.query("SELECT 'EMB:' || id || ':' || eta, COALESCE(shipment_number, reference, id::text),"
                    + " 'ETA ' || to_char(eta, 'DD/MM/YYYY') || ' (' || (?::date - eta) || ' dias)' FROM embarque"
                    + " WHERE organization_id = ? AND status NOT IN ('ENTREGUE', 'CANCELADO') AND eta < ? ORDER BY eta" + lim,
                    (rs, i) -> alvo(rs), hoje, org, hoje.minusDays(dias));
            case "RECEBIMENTO_VENCIDO" -> jdbc.query("SELECT 'REC:' || g.id, COALESCE(g.descricao, e.reference, g.id::text),"
                    + " g.currency || ' ' || g.amount || ' venceu em ' || to_char(g.due_date, 'DD/MM/YYYY') FROM pagamento g"
                    + " LEFT JOIN export e ON e.id = g.export_id AND e.organization_id = g.organization_id"
                    + " WHERE g.organization_id = ? AND g.tipo = 'RECEBIMENTO' AND g.status IN ('PENDENTE', 'ATRASADO')"
                    + " AND g.due_date < ? ORDER BY g.due_date" + lim, (rs, i) -> alvo(rs), org, hoje.minusDays(dias));
            case "SCREENING_RISCO_ALTO" -> jdbc.query("SELECT 'SCR:' || id || ':' || risk_level, entity_name, 'Risco ' || risk_level"
                    + " FROM screening WHERE organization_id = ? AND resolucao IS NULL AND risk_level IN ('ALTO', 'CRITICO')"
                    + " ORDER BY created_at DESC" + lim, (rs, i) -> alvo(rs), org);
            case "MATCH_SANCAO" -> jdbc.query("SELECT 'SAN:' || v.id, v.entidade_nome, COALESCE(l.nome, 'Lista') || ' \u2014 '"
                    + " || round(v.similaridade * 100) || '%' FROM verificacao_sancao v LEFT JOIN lista_sancoes l ON l.id = v.lista_id"
                    + " WHERE v.organization_id = ? AND v.status IN ('MATCH_POTENCIAL', 'MATCH_CONFIRMADO')"
                    + " ORDER BY v.verificado_em DESC" + lim, (rs, i) -> alvo(rs), org);
            case "REGULAMENTACAO_CRITICA" -> jdbc.query("SELECT 'REG:' || id, numero_oficial || ' \u2014 ' || titulo, pais_codigo"
                    + " FROM regulamentacao WHERE organization_id = ? AND status = 'ATIVA' AND criticidade = 'CRITICA'"
                    + " AND vigencia_inicio <= ? AND (vigencia_fim IS NULL OR vigencia_fim >= ?)" + lim,
                    (rs, i) -> alvo(rs), org, hoje, hoje);
            default -> throw new IllegalArgumentException("Fato sem consulta: " + fato);
        };
    }

    @Override
    public void notificar(UUID org, String tipo, String prioridade, String categoria, String titulo, String mensagem) {
        jdbc.update("INSERT INTO app_notification (id, organization_id, user_id, type, title, body, read, created_at,"
                + " prioridade, categoria, canal, origem) VALUES (?, ?, NULL, ?, ?, ?, false, now(), ?, ?, 'PLATAFORMA', 'Automa\u00e7\u00e3o')",
                UUID.randomUUID(), org, tipo, titulo, mensagem, prioridade, categoria);
    }

    private static Alvo alvo(ResultSet rs) throws SQLException {
        return new Alvo(rs.getString(1), rs.getString(2), rs.getString(3));
    }

    private static Regra regra(ResultSet rs) throws SQLException {
        return new Regra(rs.getObject("id", UUID.class), rs.getString("nome"), rs.getString("descricao"),
                rs.getString("categoria"), rs.getString("prioridade"), rs.getString("g"), rs.getString("c"),
                rs.getString("a"), rs.getString("status"), rs.getInt("falhas_consecutivas"),
                rs.getString("webhook_token_hash"), ts(rs, "ultima_execucao"), rs.getLong("total_execucoes"),
                rs.getLong("total_sucessos"), rs.getLong("version"), rs.getString("criado_por"), ts(rs, "created_at"),
                ts(rs, "updated_at"), ts(rs, "proxima_execucao"));
    }

    private static Instant ts(ResultSet rs, String c) throws SQLException {
        Timestamp t = rs.getTimestamp(c);
        return t == null ? null : t.toInstant();
    }
}
