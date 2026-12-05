package com.eip.modules.compliance.adapter.out.persistence;

import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import com.eip.modules.compliance.domain.port.out.LicencaPlanoAcaoPort;

/** Adapter JDBC de {@code licenca_plano_acao} e {@code licenca_plano_acao_evidencia} (V72), na transacao do chamador. */
@Repository
class LicencaPlanoAcaoJdbcAdapter implements LicencaPlanoAcaoPort {

    private static final String SELECT = "SELECT p.id, p.licenca_id, p.titulo, p.descricao, p.responsavel_id,"
            + " u.name AS responsavel_nome, p.prazo, p.prioridade, p.status, p.version FROM licenca_plano_acao p"
            + " LEFT JOIN app_user u ON u.id = p.responsavel_id WHERE p.organization_id = ?";

    private final JdbcTemplate jdbc;

    LicencaPlanoAcaoJdbcAdapter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<Plano> listar(UUID org, UUID licencaId) {
        return jdbc.query(SELECT + " AND p.licenca_id = ? ORDER BY p.prazo, p.created_at, p.id",
                (rs, i) -> mapear(rs), org, licencaId);
    }

    @Override
    public Optional<Plano> porId(UUID org, UUID licencaId, UUID planoId) {
        return jdbc.query(SELECT + " AND p.licenca_id = ? AND p.id = ?", (rs, i) -> mapear(rs), org, licencaId,
                planoId).stream().findFirst();
    }

    @Override
    public void inserir(UUID org, UUID licencaId, UUID id, Gravacao g, UUID usuario) {
        jdbc.update("INSERT INTO licenca_plano_acao (id, organization_id, licenca_id, titulo, descricao,"
                + " responsavel_id, prazo, prioridade, status, version, created_at, updated_at, created_by)"
                + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 0, now(), now(), ?)",
                id, org, licencaId, g.titulo(), g.descricao(), g.responsavelId(), g.prazo(), g.prioridade(),
                g.status(), usuario);
    }

    @Override
    public boolean atualizar(UUID org, UUID licencaId, UUID id, Gravacao g, long versaoEsperada) {
        return jdbc.update("UPDATE licenca_plano_acao SET titulo = ?, descricao = ?, responsavel_id = ?, prazo = ?,"
                + " prioridade = ?, status = ?, version = version + 1, updated_at = now()"
                + " WHERE organization_id = ? AND licenca_id = ? AND id = ? AND version = ?",
                g.titulo(), g.descricao(), g.responsavelId(), g.prazo(), g.prioridade(), g.status(), org, licencaId,
                id, versaoEsperada) == 1;
    }

    @Override
    public void inserirEvidencia(UUID org, Evidencia e) {
        jdbc.update("INSERT INTO licenca_plano_acao_evidencia (id, organization_id, plano_acao_id, storage_key, nome,"
                + " content_type, tamanho_bytes, enviado_por, enviado_em) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                e.id(), org, e.planoId(), e.storageKey(), e.nome(), e.contentType(), e.tamanhoBytes(),
                e.enviadoPor(), Timestamp.from(e.enviadoEm()));
    }

    @Override
    public List<Evidencia> evidencias(UUID org, UUID planoId) {
        return jdbc.query("SELECT id, plano_acao_id, storage_key, nome, content_type, tamanho_bytes, enviado_por,"
                + " enviado_em FROM licenca_plano_acao_evidencia WHERE organization_id = ? AND plano_acao_id = ?"
                + " ORDER BY enviado_em, id",
                (rs, i) -> new Evidencia(rs.getObject("id", UUID.class), rs.getObject("plano_acao_id", UUID.class),
                        rs.getString("storage_key"), rs.getString("nome"), rs.getString("content_type"),
                        rs.getLong("tamanho_bytes"), rs.getObject("enviado_por", UUID.class),
                        rs.getTimestamp("enviado_em").toInstant()),
                org, planoId);
    }

    private static Plano mapear(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new Plano(rs.getObject("id", UUID.class), rs.getObject("licenca_id", UUID.class),
                rs.getString("titulo"), rs.getString("descricao"), rs.getObject("responsavel_id", UUID.class),
                rs.getString("responsavel_nome"), rs.getObject("prazo", LocalDate.class),
                rs.getString("prioridade"), rs.getString("status"), rs.getLong("version"));
    }
}
