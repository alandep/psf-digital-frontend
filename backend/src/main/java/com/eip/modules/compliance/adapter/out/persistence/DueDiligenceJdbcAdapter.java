package com.eip.modules.compliance.adapter.out.persistence;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import com.eip.modules.compliance.domain.port.out.DueDiligencePort;

/** Adapter JDBC da tela Due Diligence. Consultas fixas com parametros, na transacao do chamador (RLS FORCE). */
@Repository
class DueDiligenceJdbcAdapter implements DueDiligencePort {

    private static final String SELECT = "SELECT s.id, s.entity_name, s.entidade_tipo_pessoa, s.entidade_pais,"
            + " c.name_pt AS pais_nome, s.document, s.tipo_screening, s.status, s.risk_level, s.analista_id,"
            + " a.name AS analista_nome, s.created_at, s.prazo_sla, s.resolucao, s.justificativa, s.resolvido_em,"
            + " r.name AS resolvido_nome, s.version FROM screening s"
            + " LEFT JOIN country c ON c.alpha2 = upper(btrim(s.entidade_pais))"
            + " LEFT JOIN app_user a ON a.id = s.analista_id"
            + " LEFT JOIN app_user r ON r.id = s.resolvido_por WHERE s.organization_id = ?";

    private final JdbcTemplate jdbc;

    DueDiligenceJdbcAdapter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<Linha> listar(UUID org) {
        return jdbc.query(SELECT + " ORDER BY s.created_at DESC, s.id", (rs, i) -> linha(rs), org);
    }

    @Override
    public Optional<Linha> porId(UUID org, UUID id) {
        return jdbc.query(SELECT + " AND s.id = ?", (rs, i) -> linha(rs), org, id).stream().findFirst();
    }

    @Override
    public void inserir(UUID org, UUID id, Gravacao g, Instant criadoEm) {
        jdbc.update("INSERT INTO screening (id, organization_id, entity_name, entity_type, document, status, risk_level,"
                + " lists_checked, tipo_screening, entidade_pais, entidade_tipo_pessoa, analista_id, prazo_sla,"
                + " version, created_at, updated_at) VALUES (?, ?, ?, ?, ?, 'PENDENTE', ?, ?, ?, ?, ?, ?, ?, 0, ?, ?)",
                id, org, g.entidadeNome(), g.entidadeTipoLegado(), g.documento(), g.risco(), g.tipoScreening(),
                g.tipoScreening(), g.pais(), g.tipoPessoa(), g.analistaId(), g.prazoSla(), Timestamp.from(criadoEm),
                Timestamp.from(criadoEm));
    }

    @Override
    public void atualizarAvaliacao(UUID org, UUID id, String risco, String resumo) {
        jdbc.update("UPDATE screening SET risk_level = ?, result_summary = ?, updated_at = now()"
                + " WHERE organization_id = ? AND id = ?", risco, resumo, org, id);
    }

    @Override
    public boolean resolver(UUID org, UUID id, String resolucao, String justificativa, UUID usuario, long versao) {
        return jdbc.update("UPDATE screening SET status = 'CONCLUIDO', resolucao = ?, justificativa = ?,"
                + " resolvido_em = now(), resolvido_por = ?, version = version + 1, updated_at = now()"
                + " WHERE organization_id = ? AND id = ? AND version = ? AND resolucao IS NULL",
                resolucao, justificativa, usuario, org, id, versao) == 1;
    }

    @Override
    public boolean escalar(UUID org, UUID id, UUID analistaId, long versao) {
        return jdbc.update("UPDATE screening SET status = 'EM_ANALISE', analista_id = COALESCE(?, analista_id),"
                + " version = version + 1, updated_at = now()"
                + " WHERE organization_id = ? AND id = ? AND version = ? AND resolucao IS NULL",
                analistaId, org, id, versao) == 1;
    }

    @Override
    public void registrarVerificacao(UUID org, UUID screeningId, String tipo, String status, String motivo,
            UUID usuario) {
        jdbc.update("INSERT INTO screening_verificacao (id, organization_id, screening_id, tipo_verificacao, status,"
                + " motivo, verificado_em, verificado_por) VALUES (?, ?, ?, ?, ?, ?, now(), ?)",
                UUID.randomUUID(), org, screeningId, tipo, status, motivo, usuario);
    }

    @Override
    public List<VerificacaoCadastral> verificacoes(UUID org, UUID screeningId) {
        return jdbc.query("SELECT DISTINCT ON (tipo_verificacao) tipo_verificacao, status, motivo, verificado_em"
                + " FROM screening_verificacao WHERE organization_id = ? AND screening_id = ?"
                + " ORDER BY tipo_verificacao, verificado_em DESC",
                (rs, i) -> new VerificacaoCadastral(rs.getString(1), rs.getString(2), rs.getString(3),
                        rs.getTimestamp(4).toInstant()), org, screeningId);
    }

    @Override
    public void registrarEvento(UUID org, UUID screeningId, String evento, String detalhesJson, UUID usuario) {
        jdbc.update("INSERT INTO screening_historico (id, organization_id, screening_id, evento, detalhes, usuario_id,"
                + " ocorrido_em) VALUES (?, ?, ?, ?, COALESCE(?::jsonb, '{}'::jsonb), ?, now())",
                UUID.randomUUID(), org, screeningId, evento, detalhesJson, usuario);
    }

    @Override
    public List<Evento> historico(UUID org, UUID screeningId) {
        return jdbc.query("SELECT h.id, h.evento, h.detalhes::text, u.name, h.ocorrido_em FROM screening_historico h"
                + " LEFT JOIN app_user u ON u.id = h.usuario_id WHERE h.organization_id = ? AND h.screening_id = ?"
                + " ORDER BY h.ocorrido_em DESC", (rs, i) -> new Evento(rs.getObject(1, UUID.class), rs.getString(2),
                        rs.getString(3), rs.getString(4), rs.getTimestamp(5).toInstant()), org, screeningId);
    }

    @Override
    public void inserirArquivo(UUID org, Arquivo a, UUID usuario) {
        jdbc.update("INSERT INTO screening_arquivo (id, organization_id, screening_id, storage_key, nome, content_type,"
                + " tamanho_bytes, enviado_por, enviado_em) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)", a.id(), org,
                a.screeningId(), a.storageKey(), a.nome(), a.contentType(), a.tamanhoBytes(), usuario,
                Timestamp.from(a.enviadoEm()));
    }

    private static final String SELECT_ARQ = "SELECT id, screening_id, storage_key, nome, content_type, tamanho_bytes,"
            + " enviado_em FROM screening_arquivo WHERE organization_id = ? AND screening_id = ?";

    @Override
    public List<Arquivo> arquivos(UUID org, UUID screeningId) {
        return jdbc.query(SELECT_ARQ + " ORDER BY enviado_em", (rs, i) -> arquivo(rs), org, screeningId);
    }

    @Override
    public Optional<Arquivo> arquivo(UUID org, UUID screeningId, UUID arquivoId) {
        return jdbc.query(SELECT_ARQ + " AND id = ?", (rs, i) -> arquivo(rs), org, screeningId, arquivoId).stream()
                .findFirst();
    }

    @Override
    public List<Entidade> entidades(UUID org) {
        return jdbc.query("SELECT 'CLIENTE:' || id AS id, 'CLIENTE' AS origem, name AS nome, NULL AS tipo_pessoa,"
                + " upper(btrim(country)) AS pais, document FROM customer WHERE organization_id = ?"
                + " UNION ALL SELECT 'TRANSPORTADORA:' || id, 'TRANSPORTADORA', name, 'EMPRESA', 'BR', cnpj"
                + " FROM transportadora WHERE organization_id = ?"
                + " UNION ALL SELECT 'EMPRESA:' || id, 'EMPRESA', razao_social, 'EMPRESA', 'BR', cnpj"
                + " FROM legal_entity WHERE organization_id = ? ORDER BY nome",
                (rs, i) -> new Entidade(rs.getString("id"), rs.getString("origem"), rs.getString("nome"),
                        rs.getString("tipo_pessoa"), rs.getString("pais"), rs.getString("document")),
                org, org, org);
    }

    @Override
    public List<Opcao> analistas(UUID org) {
        return jdbc.query("SELECT u.id, u.name FROM app_user u JOIN organization_membership m ON m.user_id = u.id"
                + " WHERE m.organization_id = ? AND m.status = 'ACTIVE' ORDER BY u.name",
                (rs, i) -> new Opcao(rs.getObject(1, UUID.class), rs.getString(2)), org);
    }

    @Override
    public boolean usuarioDoTenant(UUID org, UUID usuario) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM organization_membership WHERE organization_id = ? AND user_id = ?",
                Integer.class, org, usuario);
        return n != null && n > 0;
    }

    @Override
    public String nomePais(String codigo) {
        if (codigo == null) {
            return null;
        }
        return jdbc.query("SELECT name_pt FROM country WHERE alpha2 = upper(btrim(?))", (rs, i) -> rs.getString(1),
                codigo).stream().findFirst().orElse(null);
    }

    private static Arquivo arquivo(ResultSet rs) throws SQLException {
        return new Arquivo(rs.getObject("id", UUID.class), rs.getObject("screening_id", UUID.class),
                rs.getString("storage_key"), rs.getString("nome"), rs.getString("content_type"),
                rs.getLong("tamanho_bytes"), rs.getTimestamp("enviado_em").toInstant());
    }

    private static Linha linha(ResultSet rs) throws SQLException {
        Timestamp res = rs.getTimestamp("resolvido_em");
        return new Linha(rs.getObject("id", UUID.class), rs.getString("entity_name"),
                rs.getString("entidade_tipo_pessoa"), rs.getString("entidade_pais"), rs.getString("pais_nome"),
                rs.getString("document"), rs.getString("tipo_screening"), rs.getString("status"),
                rs.getString("risk_level"), rs.getObject("analista_id", UUID.class), rs.getString("analista_nome"),
                rs.getTimestamp("created_at").toInstant(), rs.getObject("prazo_sla", LocalDate.class),
                rs.getString("resolucao"), rs.getString("justificativa"), res == null ? null : res.toInstant(),
                rs.getString("resolvido_nome"), rs.getLong("version"));
    }
}
