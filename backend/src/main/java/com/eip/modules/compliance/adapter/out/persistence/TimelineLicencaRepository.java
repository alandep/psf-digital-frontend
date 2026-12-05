package com.eip.modules.compliance.adapter.out.persistence;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import com.eip.modules.compliance.api.AuditEventPublisherPort;
import com.eip.modules.compliance.domain.port.out.TimelineLicencaRepositoryPort;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Timeline_Licenca append-only sobre {@code licenca_timeline_evento} (V74): so insere e le. Cada evento
 * registrado tambem e publicado em {@code audit_event} (acao {@value #ACAO_AUDITORIA}). Executa na
 * transacao do chamador (RLS FORCE) e filtra {@code organization_id} explicitamente.
 */
@Repository
public class TimelineLicencaRepository implements TimelineLicencaRepositoryPort {

    /** Acao gravada no {@code audit_event} para cada evento da timeline. */
    public static final String ACAO_AUDITORIA = "LICENCA_TIMELINE_EVENTO";
    private static final ObjectMapper JSON = new ObjectMapper();

    private final JdbcTemplate jdbc;
    private final AuditEventPublisherPort auditoria;

    public TimelineLicencaRepository(JdbcTemplate jdbc, AuditEventPublisherPort auditoria) {
        this.jdbc = jdbc;
        this.auditoria = auditoria;
    }

    @Override
    public Evento registrar(UUID organizationId, UUID licencaId, UUID usuarioId, String evento, String origem,
            Map<String, Object> detalhes) {
        if (evento == null || evento.isBlank()) {
            throw new IllegalArgumentException("Evento da timeline e obrigatorio");
        }
        UUID id = UUID.randomUUID();
        Instant agora = Instant.now();
        String origemFinal = origem == null || origem.isBlank() ? ORIGEM_EIP : origem;
        String json = paraJson(detalhes);
        jdbc.update("INSERT INTO licenca_timeline_evento (id, organization_id, licenca_id, evento, ocorrido_em,"
                + " usuario_id, origem, detalhes) VALUES (?, ?, ?, ?, ?, ?, ?, ?::jsonb)",
                id, organizationId, licencaId, evento, Timestamp.from(agora), usuarioId, origemFinal, json);
        auditoria.publicar(organizationId, usuarioId, ACAO_AUDITORIA, "LICENCA", licencaId.toString());
        return new Evento(id, licencaId, evento, agora, usuarioId, origemFinal, json);
    }

    @Override
    public List<Evento> listar(UUID organizationId, UUID licencaId, int pagina, int tamanho) {
        int limite = Math.max(1, Math.min(tamanho, TAMANHO_PAGINA));
        long deslocamento = (long) Math.max(0, pagina) * limite;
        return jdbc.query("SELECT id, licenca_id, evento, ocorrido_em, usuario_id, origem, detalhes::text"
                + " FROM licenca_timeline_evento WHERE organization_id = ? AND licenca_id = ?"
                + " ORDER BY ocorrido_em DESC, id DESC LIMIT ? OFFSET ?",
                (rs, i) -> new Evento(rs.getObject("id", UUID.class), rs.getObject("licenca_id", UUID.class),
                        rs.getString("evento"), rs.getTimestamp("ocorrido_em").toInstant(),
                        rs.getObject("usuario_id", UUID.class), rs.getString("origem"), rs.getString(7)),
                organizationId, licencaId, limite, deslocamento);
    }

    @Override
    public long contar(UUID organizationId, UUID licencaId) {
        Long n = jdbc.queryForObject("SELECT count(*) FROM licenca_timeline_evento WHERE organization_id = ?"
                + " AND licenca_id = ?", Long.class, organizationId, licencaId);
        return n == null ? 0 : n;
    }

    private static String paraJson(Map<String, Object> detalhes) {
        try {
            return JSON.writeValueAsString(detalhes == null ? new LinkedHashMap<>() : detalhes);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("Detalhes da timeline nao serializaveis", e);
        }
    }
}
