package com.eip.modules.compliance.adapter.out.persistence;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import com.eip.modules.compliance.domain.model.VerificacaoStatus;
import com.eip.modules.compliance.domain.model.VerificacaoTipo;
import com.eip.modules.compliance.domain.motor.MotorCompliance.Origem;
import com.eip.modules.compliance.domain.motor.MotorCompliance.RestricaoRegulatoria;
import com.eip.modules.compliance.domain.motor.MotorCompliance.Severidade;
import com.eip.modules.compliance.domain.motor.MotorCompliance.TipoRestricao;
import com.eip.modules.compliance.domain.motor.MotorCompliance.Verificacao;
import com.eip.modules.compliance.domain.port.out.LicencaVerificacaoPort;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Adapter JDBC das entradas das verificacoes e de {@code licenca_verificacao} (V70, append-only).
 * Consultas fixas com parametros; executa na transacao do chamador (RLS FORCE).
 */
@Repository
class LicencaVerificacaoJdbcAdapter implements LicencaVerificacaoPort {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final TypeReference<List<Map<String, String>>> ORIGENS = new TypeReference<>() {
    };

    private final JdbcTemplate jdbc;

    LicencaVerificacaoJdbcAdapter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public int contarDocumentos(UUID organizationId, UUID licencaId) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM licenca_documento WHERE organization_id = ?"
                + " AND licenca_id = ?", Integer.class, organizationId, licencaId);
        return n == null ? 0 : n;
    }

    @Override
    public List<RestricaoRegulatoria> restricoesPara(UUID organizationId, String paisCodigo, UUID productId) {
        if (paisCodigo == null || paisCodigo.isBlank() || productId == null) {
            return List.of();
        }
        return jdbc.query("SELECT id, tipo, severidade, data_inicio, data_fim FROM restricao_regulatoria"
                + " WHERE organization_id = ? AND upper(pais_codigo) = upper(?) AND product_id = ?"
                + " ORDER BY data_inicio DESC, id",
                (rs, i) -> new RestricaoRegulatoria(rs.getString("id"), mapearTipo(rs.getString("tipo")),
                        Severidade.valueOf(rs.getString("severidade")),
                        rs.getObject("data_inicio", LocalDate.class), rs.getObject("data_fim", LocalDate.class)),
                organizationId, paisCodigo.trim(), productId);
    }

    @Override
    public Map<VerificacaoTipo, Registro> ultimasPorTipo(UUID organizationId, UUID licencaId) {
        Map<VerificacaoTipo, Registro> out = new EnumMap<>(VerificacaoTipo.class);
        jdbc.query("SELECT DISTINCT ON (tipo) tipo, status, aplicavel, pontuacao_risco, origem::text, observacoes,"
                + " verificado_em, verificado_por FROM licenca_verificacao"
                + " WHERE organization_id = ? AND licenca_id = ? ORDER BY tipo, verificado_em DESC, id DESC",
                rs -> {
                    VerificacaoTipo tipo = VerificacaoTipo.valueOf(rs.getString("tipo"));
                    out.put(tipo, new Registro(tipo, VerificacaoStatus.valueOf(rs.getString("status")),
                            rs.getBoolean("aplicavel"), rs.getInt("pontuacao_risco"),
                            lerOrigens(rs.getString(5)), rs.getString("observacoes"),
                            rs.getTimestamp("verificado_em").toInstant(),
                            rs.getObject("verificado_por", UUID.class)));
                }, organizationId, licencaId);
        return out;
    }

    @Override
    public void inserir(UUID organizationId, UUID licencaId, UUID usuarioId, List<Verificacao> verificacoes,
            Instant em) {
        for (Verificacao v : verificacoes) {
            jdbc.update("INSERT INTO licenca_verificacao (id, organization_id, licenca_id, tipo, status, aplicavel,"
                    + " pontuacao_risco, origem, verificado_em, verificado_por)"
                    + " VALUES (?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?, ?)",
                    UUID.randomUUID(), organizationId, licencaId, v.tipo().name(), v.status().name(), v.aplicavel(),
                    v.pontuacaoRisco(), origensJson(v.origens()), Timestamp.from(em), usuarioId);
        }
    }

    private static TipoRestricao mapearTipo(String tipo) {
        return switch (tipo) {
            case "EMBARGO" -> TipoRestricao.EMBARGO;
            case "PROIBICAO" -> TipoRestricao.PROIBICAO;
            case "OUTRA" -> TipoRestricao.OUTRA;
            default -> TipoRestricao.RESTRICAO_PARCIAL;
        };
    }

    private static String origensJson(List<Origem> origens) {
        List<Map<String, String>> itens = new ArrayList<>();
        for (Origem o : origens) {
            Map<String, String> m = new LinkedHashMap<>();
            m.put("kind", o.kind());
            m.put("id", o.id());
            itens.add(m);
        }
        try {
            return JSON.writeValueAsString(itens);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Origens da verificacao nao serializaveis", e);
        }
    }

    private static List<Origem> lerOrigens(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            List<Origem> out = new ArrayList<>();
            for (Map<String, String> m : JSON.readValue(json, ORIGENS)) {
                out.add(new Origem(m.get("kind"), m.get("id")));
            }
            return List.copyOf(out);
        } catch (JsonProcessingException e) {
            return List.of();
        }
    }
}
